import java.io.*; // TCP/HTTP 输入输出流、字节缓冲以及 IOException。
import java.net.*; // ServerSocket 监听连接，Socket 与单个客户端通信。
import java.nio.charset.StandardCharsets; // 客户端与服务端统一使用 UTF-8 编码。
import java.nio.file.*; // 网络排行榜文件的路径、读取、写入和原子替换。
import java.util.*; // Map、Set、Properties、集合排序等工具。
import java.util.concurrent.*; // Semaphore 限制 TCP 连接数，Executors 提供 HTTP 线程池。
import com.sun.net.httpserver.*; // JDK 自带的 HTTP 服务器与请求/响应上下文。

/**
 * 实验五独立 Java 17 服务端，运行在电脑上，不依赖 Android 类或第三方库。
 * TCP 部分：accept 接受连接 → 每个连接执行 serve → 同难度组成 Room → 同步状态/结算。
 * HTTP 部分：GET/POST /api/ranks → 查询排行榜或保存上传成绩。
 * TCP 协议使用 UTF-8、Tab 分字段、换行分帧；与 HTTP 的 JSON 响应格式分别处理。
 */
public final class AircraftServer {
    // 等待表：key 为 EASY/NORMAL/HARD，value 为该难度当前唯一的等待玩家。
    // 同难度第二人到达后移除第一人并建立房间，因此无需在这里存放已开局玩家。
    // HashMap 本身不是线程安全容器，所有访问均放在 synchronized(waiting) 内。
    private static final Map<String,Peer> waiting = new HashMap<>();
    // 最多同时服务 64 个 TCP 连接；接入时 acquire 名额，serve 结束时 release 归还。
    // 等待中的玩家也占连接名额；此限制不用于 HTTP 请求线程池。
    private static final Semaphore slots = new Semaphore(64);
    // 网络排行榜的内存副本：key 是原始成绩 UUID，value 是 难度\t姓名\t分数。
    // Android 本地榜使用 SQLite；这里的服务端榜单使用 Properties 文件持久化。
    private static final Properties ranks=new Properties();
    private static Path data; // 正式数据文件的绝对路径，由 main 的第 4 个参数指定。

    /** 对 JOIN 和排行榜请求共用的难度白名单校验。 */
    private static boolean difficulty(String d) {
        return Set.of("EASY", "NORMAL", "HARD").contains(d); // 只接受约定的枚举名称。
    }

    /**
     * 从 TCP 字节流读取一条以换行结束的消息，不把换行本身放入返回值。
     * TCP 不保留 send 的消息边界；一条消息可能拆开送达，多条也可能连着到达。
     * 因此这里逐字节累积，遇到换行才解码一整帧；遇到 EOF 则返回 null。
     */
    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); // 当前这一帧的字节缓冲。
        int c; // read() 返回 0~255 的字节值；-1 表示流结束。
        while ((c = in.read()) != -1) { // 没有数据时阻塞等待，受 Socket 读取超时约束。
            if (c == 10) return b.toString(StandardCharsets.UTF_8); // 10 是换行字节。
            if (b.size() >= 256) throw new IOException("frame too large"); // 最多 256 字节正文。
            b.write(c); // 先缓存原始字节，整帧解码时不会把中文多字节字符拆坏。
        }
        return null; // 连接结束时未带换行的残余内容也会丢弃，不当成完整业务消息。
    }

    /** 一个 Peer 对应一个已接受的客户端连接，以及该玩家在当前对战中的状态。 */
    private static final class Peer {
        final Socket socket; // 该玩家专属的 TCP 连接，关闭它即可结束收发。
        final PrintWriter out; // 向该玩家发送 UTF-8 文本帧的输出工具。
        String mode; // JOIN 声明的难度，用于同难度配对。
        // 初始为 null；匹配线程建立房间后赋值，volatile 让另一连接线程及时可见。
        volatile Room room;
        int index, score; // index 是房间内编号 0/1；score 默认从 0 开始。
        boolean dead; // 默认 false；收到合法 UPDATE 后更新死亡状态。

        Peer(Socket s) throws IOException {
            socket = s; // 保存 accept 返回的连接，而非再创建一个新连接。
            out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(),
                    StandardCharsets.UTF_8), true); // true 表示 println 后自动刷新输出。
        }

        synchronized void send(String s) {
            // 不同线程可能向同一玩家发送广播/PONG，加锁使调用串行；println 补上帧尾换行。
            // PrintWriter 的写入错误通常记录在内部，此方法本身未检查 checkError。
            out.println(s);
        }

        void close() {
            try {
                socket.close(); // 释放连接，也使阻塞在输入流读取的线程退出。
            } catch (IOException ignored) { } // 清理阶段忽略关闭失败，不遮盖原始错误。
        }
    }

    /**
     * 一个 Room 只管理两名玩家，广播范围限定在这个数组内，各局状态彼此独立。
     * start/update/pose/leave 使用同一房间对象锁，串行处理开局、更新、结算和取消。
     * 客户端运行敌机和碰撞并上报结果；服务器保存上报状态、转发坐标并统一裁决胜负。
     */
    private static final class Room {
        final Peer[] players; // 长度为 2，位置 0/1 同时决定协议中的玩家编号。
        boolean ended; // 默认为 false；正常结算或取消后设为 true，防止重复处理。

        Room(Peer a, Peer b) {
            players = new Peer[]{a, b}; // 先来的等待玩家在 0，后来的玩家在 1。
            a.room = b.room = this; // 两个 Peer 都指向同一个 Room，后续据此查找对手。
            a.index = 0; // 玩家 a 在 STATE/RESULT 中读取第 0 份数据。
            b.index = 1; // 玩家 b 在 STATE/RESULT 中读取第 1 份数据。
        }

        synchronized void start() {
            players[0].send("START\t0"); // 通知第一人开局并分配编号 0。
            players[1].send("START\t1"); // 通知第二人开局并分配编号 1。
        }

        /** 处理一个玩家的 UPDATE score dead，广播双方快照，并在双方死亡后结算。 */
        synchronized void update(Peer p, int score, boolean dead) throws IOException {
            if (ended) return; // 已经结算/取消的房间不再改变分数。
            // 分数不能倒退；已经死亡的玩家也不能改分或把 dead 改回 false。
            // 非负分数由 serve 先检查，这里继续检查前后状态转换是否合理。
            if (score < p.score || (p.dead && (score != p.score || !dead)))
                throw new IOException("invalid transition"); // 异常交给 serve 取消并清理连接。
            p.score = score; // 校验通过后保存该玩家最新分数。
            p.dead = dead; // 保存该玩家死亡状态；另一玩家状态保留原值。
            // STATE 固定顺序为：分数0、分数1、死亡0、死亡1；boolean 在协议中编码为 0/1。
            broadcast("STATE\t" + players[0].score + "\t" + players[1].score + "\t"
                    + (players[0].dead ? 1 : 0) + "\t" + (players[1].dead ? 1 : 0));
            if (players[0].dead && players[1].dead) { // 一人死亡仍继续；两人死亡才结束整场。
                ended = true; // 在广播结果前标记终结，使同一房间最多结算一次。
                // RESULT 固定顺序为：最终分数0、最终分数1、胜者编号。
                // 三元表达式先判平局（-1），否则高分者为 0 或 1，两端收到同一裁决。
                broadcast("RESULT\t" + players[0].score + "\t" + players[1].score + "\t"
                        + (players[0].score == players[1].score ? -1
                        : players[0].score > players[1].score ? 0 : 1));
            }
        }

        void broadcast(String s) {
            for (Peer p : players) p.send(s); // 仅向本房间两人发送；调用方持有房间锁。
        }

        /** 处理 POSE x y hp；服务器验证后附加发送者编号，只转发给另一名玩家。 */
        synchronized void pose(Peer p, float x, float y, int hp) throws IOException {
            // 拒绝 NaN/无穷大、画布外的飞机中心和非法血量。
            // 逻辑画布 512×768，飞机宽 100、高 83，所以中心边界为半宽/半高向内收缩。
            if (!Float.isFinite(x) || !Float.isFinite(y) || x < 50 || x > 462
                    || y < 41.5f || y > 726.5f || hp < 0 || hp > 100)
                throw new IOException("invalid POSE");
            if (!ended) // 已终结的房间不再向对方转发飞机状态。
                for (Peer other : players) // 遍历本局两个玩家。
                    if (other != p) // 排除发送者本人，不需要把坐标原样回传给自己。
                        other.send("POSE\t" + p.index + "\t" + x + "\t" + y + "\t" + hp);
        }

        synchronized void leave() {
            if (!ended) { // 只有尚在进行中的房间需要取消；正常结算后断开不再发 ABORT。
                ended = true; // 先终结，避免另一连接线程再次取消或继续结算。
                broadcast("ABORT\t对方断线，对战取消"); // 取消不判胜负，让页面明确提示。
                for (Peer p : players) p.close(); // 关闭两人连接，两边各自进入 finally 清理。
            }
        }
    }

    /**
     * 每个已获连接名额的客户端由一个线程执行此方法。
     * 处理顺序：读 JOIN → 版本确认 → 等待/配对 → 循环读消息 → 异常或 EOF 后统一清理。
     */
    private static void serve(Socket s) {
        Peer p = null; // 构造 Peer 前也可能失败，因此 finally 要分情况清理。
        try {
            s.setSoTimeout(15000); // 一次阻塞读取连续 15 秒无数据会超时。
            s.setTcpNoDelay(true); // 关闭 Nagle 延迟，及时输出对战中的短消息。
            p = new Peer(s); // 将原始连接封装成带状态与发送方法的玩家对象。
            String hello = line(s.getInputStream()); // 第一帧必须用于加入匹配。
            if (hello == null) return; // 客户端还没发完 JOIN 就关闭，仍会执行 finally。
            String[] h = hello.split("\t", -1); // -1 保留末尾空字段，使字段数校验准确。
            if (h.length != 2 || !h[0].equals("JOIN") || !difficulty(h[1]))
                throw new IOException("invalid JOIN"); // 仅接受 JOIN + 合法难度这两个字段。
            p.mode = h[1]; // 保存难度，后续用作等待表的 key。
            p.send("WELCOME\t2"); // 告诉客户端本服务器支持第 2 版双飞机协议。
            synchronized (waiting) { // 两个连接线程不能同时取走同一位等待玩家。
                Peer other = waiting.remove(p.mode); // 找同难度等待者，并从等待表移除。
                if (other == null) {
                    waiting.put(p.mode, p); // 暂无人可配对，登记自己等待下一人。
                    p.send("WAIT"); // 页面显示等待，不启动游戏模型。
                } else {
                    Room r = new Room(other, p); // 凑齐两人，创建彼此独立的对战房间。
                    r.start(); // 向两人发送 START，从等待状态进入对战状态。
                }
            }
            String frame; // 每次保存 line 读取的一条完整消息。
            while ((frame = line(s.getInputStream())) != null) { // 等待时和开局后都持续收消息。
                if (frame.equals("PING")) {
                    p.send("PONG"); // 立即回复心跳，不需要等到匹配成功。
                    continue; // 心跳不作为 UPDATE/POSE 解析，也不改变分数。
                }
                String[] a = frame.split("\t", -1); // 保留空字段，按实际消息类型校验。
                if (a.length == 4 && a[0].equals("POSE") && p.room != null) {
                    // 第 1/2 字段为浮点坐标，第 3 字段为整数 HP；格式错误也进入 catch。
                    p.room.pose(p, Float.parseFloat(a[1]), Float.parseFloat(a[2]),
                            Integer.parseInt(a[3]));
                    continue; // 已处理坐标帧，不再往下按 UPDATE 解释。
                }
                // 其余消息必须是 UPDATE score dead：恰好三字段、已开局、dead 仅为 0/1。
                if (a.length != 3 || !a[0].equals("UPDATE") || p.room == null
                        || !(a[2].equals("0") || a[2].equals("1")))
                    throw new IOException("invalid UPDATE");
                int score = Integer.parseInt(a[1]); // 文本分数转 int；非法格式/溢出会报错。
                if (score < 0) throw new IOException("negative score"); // 拒绝负分。
                p.room.update(p, score, a[2].equals("1")); // 转成 boolean 后交给房间更新/结算。
            }
        } catch (Exception e) {
            // 输出连接地址、异常类型和原因，便于区分超时、协议错误或状态非法。
            System.err.println("DISCONNECT " + s.getRemoteSocketAddress() + " "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally { // 正常 EOF、return 或异常都会到这里，避免连接与等待项遗留。
            if (p != null) {
                synchronized (waiting) {
                    // 只有 value 仍是自己才移除，避免误删同难度后来进入的等待者。
                    waiting.remove(p.mode, p);
                }
                if (p.room != null) p.room.leave(); // 未结算的对战取消；已结算房间不重复通知。
                p.close(); // Peer 已创建，统一通过其 close 释放 Socket。
            } else try {
                s.close(); // Peer 构造失败时，仍要关闭原始连接。
            } catch (IOException ignored) { } // 清理异常不影响后续归还名额。
            slots.release(); // 归还 accept 成功预留的一个连接名额；本线程只归还一次。
        }
    }

    /** 将普通字符串转换为合法 JSON 字符串，处理姓名中的引号、反斜杠等字符。 */
    private static String json(String value) {
        StringBuilder b = new StringBuilder("\""); // JSON 字符串以双引号开始。
        for (char c : value.toCharArray()) { // 逐个检查字符，不能直接拼接不可信文本。
            if (c == '"' || c == '\\') b.append('\\').append(c); // 引号/反斜杠前加转义符。
            else if (c < 32) b.append(String.format("\\u%04x", (int)c)); // 控制字符写成转义形式。
            else b.append(c); // 普通字符（包括中文）原样保留。
        }
        return b.append('"').toString(); // 补上结束引号，得到完整 JSON 字符串值。
    }

    /** 解析 URL 查询参数或表单体，例如 difficulty=EASY 或 id=...&name=...&score=120。 */
    private static Map<String,String> form(String text) {
        Map<String,String> m = new HashMap<>(); // 保存解码后的 字段名→字段值。
        for (String part : text.split("&")) { // & 分隔不同字段，编码后的 %26 不会被误拆。
            String[] a = part.split("=", 2); // 只按第一个等号拆成键和值。
            if (a.length == 2) m.put(URLDecoder.decode(a[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(a[1], StandardCharsets.UTF_8)); // 恢复中文和被编码的符号。
        }
        return m; // 缺失字段由后续校验处理；同名字段会由后值覆盖前值。
    }

    /** 统一写回 HTTP 状态、JSON 内容类型和 UTF-8 响应体。 */
    private static void reply(HttpExchange e, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8); // 内容长度必须用字节数。
        e.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        e.sendResponseHeaders(status, bytes.length); // 先发状态码及响应长度，再写正文。
        try (OutputStream out = e.getResponseBody()) { // 自动关闭本次响应输出流。
            out.write(bytes); // 客户端读取的 JSON 文本由这里发送。
        }
    }

    /** GET 的核心：按难度筛选、按分数排序、截取最多 100 条并返回 JSON。 */
    private static synchronized String getRanks(String mode) {
        // synchronized 与 add 共用类锁，查询时不会读到一次上传的中间状态。
        List<String[]> rows = new ArrayList<>(); // 每行临时表示为 [id, name, score]。
        for (String id : ranks.stringPropertyNames()) { // 遍历内存中已经加载/成功保存的记录。
            String[] r = ranks.getProperty(id).split("\t", -1); // 原存储为 [difficulty,name,score]。
            if (r[0].equals(mode)) rows.add(new String[]{id, r[1], r[2]}); // 只取所选难度。
        }
        rows.sort(Comparator.<String[]>comparingInt(r -> Integer.parseInt(r[2]))
                .reversed().thenComparing(r -> r[0])); // 分数降序；同分再按 ID 升序，次序稳定。
        StringJoiner j = new StringJoiner(",", "[", "]"); // 用逗号连接对象，外侧加数组括号。
        for (String[] r : rows.subList(0, Math.min(100, rows.size()))) // 不足 100 条就全部返回。
            j.add("{\"id\":" + json(r[0]) + ",\"name\":" + json(r[1])
                    + ",\"score\":" + r[2] + "}"); // 文本需转义，数字不加引号。
        return j.toString(); // 没有记录时 StringJoiner 自然生成 []。
    }

    /** POST 的核心：校验、按 UUID 去重、先持久化成功，再更新内存榜单。 */
    private static synchronized void add(Map<String,String> m) throws IOException {
        // 与查询共用类锁；两个上传也不能同时做“检查 ID→保存”，避免竞争。
        String id = m.get("id"), name = m.get("name"), mode = m.get("difficulty");
        int score = Integer.parseInt(m.get("score")); // 非数字/超出 int 范围会被路由转换为 400。
        UUID.fromString(id); // 要求记录 ID 能解析为 UUID；缺失或格式非法均拒绝。
        // 姓名需有非空白内容、长度最多 20 个 UTF-16 单位，且不能包含 Tab/换行等控制字符。
        // 限制控制字符也保护了内部使用 Tab 分隔存储的格式。
        if (!difficulty(mode) || name == null || name.trim().isEmpty() || name.length() > 20
                || name.chars().anyMatch(c -> c < 32) || score < 0)
            throw new IllegalArgumentException(); // 只接受已知难度及非负分数。
        if (ranks.containsKey(id)) { // 同一个本地成绩多次上传，携带的是同一个 UUID。
            if (!ranks.getProperty(id).equals(mode + "\t" + name + "\t" + score))
                throw new IllegalArgumentException(); // 相同 ID 却内容不同，作为冲突拒绝。
            return; // 相同 ID 且内容相同，视为成功重试；不重复写入，这就是幂等。
        }
        if (ranks.size() >= 10000) throw new IOException("capacity"); // 限制服务端存储规模。
        Properties next = new Properties(); // 先构造候选数据，不直接污染当前有效内存数据。
        next.putAll(ranks); // 复制全部原有记录。
        next.setProperty(id, mode + "\t" + name + "\t" + score); // 添加本次上传的记录。
        // 临时文件与正式文件在同一目录，为原子替换提供相同文件系统条件。
        Path tmp = Files.createTempFile(data.getParent(), "ranks-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(tmp)) {
                next.store(out, "AircraftWar network ranks"); // 先完整写临时文件并关闭输出流。
            }
            // 文件系统支持时原子替换；不支持/写失败则抛异常，不把失败当上传成功。
            Files.move(tmp, data, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            ranks.clear(); // 只有正式文件替换成功后，才替换内存中的榜单。
            ranks.putAll(next); // 后续 GET 即可读到新成绩。
        } finally {
            Files.deleteIfExists(tmp); // 失败时清理残留临时文件；移动成功时原位置已不存在。
        }
    }
    /** 程序入口：解析启动参数、恢复榜单、启动 HTTP，最后持续监听 TCP 连接。 */
    public static void main(String[] args) throws Exception {
        // args[0] 为监听地址；默认只接受本机接口，局域网演示可传入 0.0.0.0。
        String bind = args.length > 0 ? args[0] : "127.0.0.1";
        int tcp = args.length > 1 ? Integer.parseInt(args[1]) : 8888, // args[1] 为 TCP 对战端口。
                http = args.length > 2 ? Integer.parseInt(args[2]) : 8080; // args[2] 为 HTTP 榜单端口。
        // 排行榜文件路径使用第 4 个启动参数；未传时采用下面的相对路径并转成绝对路径。
        data = Path.of(args.length > 3 ? args[3] : "server-data/ranks.properties").toAbsolutePath();
        Files.createDirectories(data.getParent()); // 首次启动先创建存储目录。
        if (Files.exists(data)) try (InputStream in = Files.newInputStream(data)) {
            ranks.load(in); // 重启时从文件恢复榜单，所以服务器重启不等于清空成绩。
        }
        // HTTP 默认端口为 8080；32 是等待接受连接的队列提示值，不是榜单条数。
        HttpServer hs = HttpServer.create(new InetSocketAddress(bind, http), 32);
        hs.setExecutor(Executors.newFixedThreadPool(4)); // 四个线程处理 HTTP 请求。
        hs.createContext("/api/ranks", e -> { // e 表示本次请求及对应响应的上下文。
            try {
                // createContext 按前缀匹配，这里再校验精确路径，拒绝 /api/ranks/xxx。
                if (!e.getRequestURI().getPath().equals("/api/ranks")) {
                    reply(e, 404, "{}"); // 该上下文中收到的错误路径返回 Not Found。
                    return;
                }
                if (e.getRequestMethod().equals("GET")) {
                    // 例如原始查询串为 difficulty=EASY；没有查询串时使用空字符串。
                    String mode = form(Objects.toString(e.getRequestURI().getRawQuery(), ""))
                            .getOrDefault("difficulty", "EASY"); // 未指定难度默认简单。
                    if (!difficulty(mode)) throw new IllegalArgumentException(); // 拒绝未知难度。
                    reply(e, 200, getRanks(mode)); // 返回按分排序、最多 100 条的 JSON 数组。
                } else if (e.getRequestMethod().equals("POST")) {
                    // 多读 1 字节即可判断请求体是否超出 4096 字节，无需无限读入内存。
                    byte[] b = e.getRequestBody().readNBytes(4097);
                    if (b.length > 4096) {
                        reply(e, 413, "{}"); // Payload Too Large：请求体过大。
                        return;
                    }
                    add(form(new String(b, StandardCharsets.UTF_8))); // 解码表单并校验/保存记录。
                    reply(e, 200, "{\"ok\":true}"); // add 成功返回后才向手机确认上传成功。
                } else reply(e, 405, "{}"); // 该接口仅支持 GET/POST，其余方法拒绝。
            } catch (IllegalArgumentException | NullPointerException ex) {
                reply(e, 400, "{\"error\":\"invalid record\"}"); // 缺字段、非法值或 ID 冲突。
            } catch (Exception ex) {
                reply(e, 500, "{\"error\":\"storage failure\"}"); // 文件保存等服务器内部错误。
            } finally {
                e.close(); // 不论哪个分支退出，都关闭本次 HTTP 交换资源。
            }
        });
        hs.start(); // 开始服务；HTTP 在线程池内处理，不阻塞后面的 TCP 监听循环。
        // ServerSocket 是监听入口，每次 accept 返回的是与某一个玩家通信的独立 Socket。
        try (ServerSocket server = new ServerSocket()) { // 退出该范围时自动关闭监听 Socket。
            server.bind(new InetSocketAddress(bind, tcp)); // 在指定接口和 TCP 端口等待连接。
            System.out.println("READY TCP=" + tcp + " HTTP=" + http + " bind=" + bind); // 启动成功日志。
            while (true) { // 主线程不断接入玩家；已有连接的收发由各自线程处理。
                Socket s = server.accept(); // 无新连接时阻塞；返回后得到该玩家的连接。
                if (slots.tryAcquire()) // 尝试占用名额，达到 64 个上限时立即返回 false。
                    new Thread(() -> serve(s), "peer").start(); // 有名额才启动该连接的处理线程。
                else s.close(); // 超出上限则关闭新连接；未占名额，所以无需 release。
            }
        }
    }
}
