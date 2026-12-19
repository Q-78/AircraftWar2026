package edu.hitsz.aircraftwar;

import android.app.*; // Activity 页面，以及选择本地成绩时使用的 AlertDialog。
import android.os.Bundle; // Activity 创建时接收的状态参数。
import android.widget.*; // TextView、ListView、ArrayAdapter 和 Toast 等界面组件。
import edu.hitsz.aircraftwar.rank.*; // 实验四已有的成绩对象、DAO 接口和 SQLite 实现。
import java.net.*; // URL、HttpURLConnection 和表单字段编码工具 URLEncoder。
import java.io.*; // HTTP 请求/响应的输入输出流，以及 IOException。
import java.util.*; // List 和 ArrayList，用来存放成绩与显示文本。
import java.util.concurrent.*; // 单线程执行器，让网络与数据库操作离开 UI 主线程。
import org.json.*; // 解析服务器返回的 JSON 数组与 JSON 对象。

/**
 * 实验五的额外网络功能：网络排行榜。
 * 查询：进入页面/点击刷新 → 后台 GET → 解析 JSON → 主线程更新 ListView。
 * 上传：后台读取本地 SQLite → 主线程选一条记录 → 后台 POST → 成功后重新查询。
 * 页面只展示服务器给出的顺序；按分数排序和网络榜单持久化由服务器完成。
 * 上传由用户主动选择，不会自动上传全部本地成绩，也不会删除/修改原本地记录。
 * 当前使用 HttpURLConnection，POST 发送 URL 编码表单，GET 返回 JSON；未使用 OkHttp。
 */
public final class CloudActivity extends Activity {
    // 所有查询、读取本地成绩和上传任务依次执行；不能在 UI 主线程进行耗时 I/O。
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    // 后台线程也需要检查页面是否销毁，因此使用 volatile 保证跨线程可见性。
    private volatile boolean destroyed;
    // 保存当前请求的连接，页面关闭时可主动 disconnect，避免继续占用网络资源。
    private volatile HttpURLConnection connection;
    private Difficulty mode; // 本页查询/上传的难度，由大厅 Intent 传入。
    private String endpoint; // 例如 http://10.0.2.2:8080/api/ranks。
    private TextView status; // 显示加载中、请求失败、记录数量等提示。
    private boolean busy; // 仅在主线程读写，防止快速重复点击造成任务堆积。
    private AlertDialog picker; // 记录选择弹窗的引用，销毁页面时一并关闭。

    public void onCreate(Bundle b) {
        super.onCreate(b); // 先调用父类完成 Activity 初始化。
        setContentView(R.layout.activity_cloud); // 加载网络排行榜 XML 后再获取控件。
        mode = Difficulty.parse(getIntent().getStringExtra("difficulty")); // 读取难度枚举。
        // 主机、端口来自联机大厅；路径与服务端注册的 /api/ranks 必须完全一致。
        endpoint = "http://" + getIntent().getStringExtra("host") + ":"
                + getIntent().getIntExtra("http", 8080) + "/api/ranks";
        status = findViewById(R.id.cloud_status); // 找到用于显示状态的文本框。
        findViewById(R.id.cloud_refresh).setOnClickListener(v -> refresh()); // 手动 GET 刷新。
        findViewById(R.id.cloud_upload).setOnClickListener(v -> choose()); // 先选本地成绩再上传。
        findViewById(R.id.cloud_back).setOnClickListener(v -> finish()); // 关闭当前页面返回大厅。
        refresh(); // 首次打开页面时主动加载一次，不必再点刷新按钮。
    }

    /**
     * 共用 HTTP 请求方法，只由 worker 后台线程调用。
     * body == null：保留 HttpURLConnection 默认的 GET，查询榜单；
     * body != null：改用 POST，把 body 作为表单请求体上传成绩。
     * 返回的是 UTF-8 文本：GET 为 JSON 数组，POST 成功为 {"ok":true}。
     */
    private String request(String body) throws Exception {
        // 传难度查询参数；POST 的难度仍以其表单请求体字段为准。
        HttpURLConnection c = (HttpURLConnection) new URL(
                endpoint + "?difficulty=" + mode.name()).openConnection();
        connection = c; // 让 onDestroy 能找到正在使用的连接。
        try {
            if (destroyed) throw new IOException(); // 页面已关闭就不继续发送请求。
            c.setConnectTimeout(5000); // 建立连接最多等待 5 秒。
            c.setReadTimeout(5000); // 读取无响应时最多等待 5 秒，避免一直卡住。
            c.setInstanceFollowRedirects(false); // 不自动跟随重定向到另一个地址。
            if (body != null) { // 有请求体时表示这次操作是上传。
                c.setRequestMethod("POST"); // HTTP 方法改为 POST。
                c.setDoOutput(true); // 允许写入请求体；GET 分支不需要输出流。
                c.setRequestProperty("Content-Type",
                        "application/x-www-form-urlencoded; charset=utf-8"); // 声明表单格式。
                byte[] bytes = body.getBytes("UTF-8"); // 先按 UTF-8 编码为真实发送字节。
                c.setFixedLengthStreamingMode(bytes.length); // 长度按字节计，中文不能按字符数算。
                try (OutputStream out = c.getOutputStream()) { // 获取并自动关闭请求输出流。
                    out.write(bytes); // 写入 id、name、score、difficulty 四个字段。
                }
            }
            // 当前协议只把 200 当成功；400、413、500 等都会进入页面失败提示。
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            // try-with-resources 保证输入流和内存缓冲在成功/异常时都能关闭。
            try (InputStream in = c.getInputStream();
                    ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] bytes = new byte[2048]; // 每次最多读取 2 KB，不依赖一次读完整个响应。
                int n; // 本轮实际读取的字节数；-1 表示响应结束。
                while ((n = in.read(bytes)) != -1) {
                    // 响应最多允许 128 KB，避免异常服务器让内存缓冲无限增长。
                    if (out.size() + n > 131072) throw new IOException("响应过大");
                    out.write(bytes, 0, n); // 只复制实际读到的 n 字节，忽略缓冲区其余内容。
                }
                return out.toString("UTF-8"); // 收齐后统一解码，避免拆开中文多字节字符。
            }
        } finally {
            c.disconnect(); // 无论请求成功与否都释放本次 HTTP 连接资源。
            connection = null; // 告诉生命周期清理逻辑，当前已没有请求占用该连接。
        }
    }

    /** 后台异常统一交回主线程处理，网络失败不会改动本地 SQLite 成绩。 */
    private void failure(Exception e) {
        runOnUiThread(() -> { // 控件修改和 busy 状态恢复必须回到主线程。
            if (destroyed) return; // 页面已关闭时忽略迟到的回调。
            busy = false; // 解除忙碌状态，允许用户点击重试。
            status.setText("请求失败，本地记录未改变；请检查服务器后重试（"
                    + e.getMessage() + "）"); // 展示异常原因，例如 HTTP 400 或连接失败。
        });
    }

    /** 查询流程：GET → 解析服务器 JSON 数组 → 保持服务器顺序显示列表。 */
    private void refresh() {
        if (busy) return; // 已有任务时忽略重复刷新。
        busy = true; // 在提交后台任务之前占用操作状态。
        status.setText("正在读取网络榜单…"); // 先反馈加载状态，避免用户误以为没响应。
        worker.execute(() -> { // 以下联网和解析在工作线程执行。
            try {
                JSONArray rows = new JSONArray(request(null)); // null 选择 GET，返回值应为数组。
                ArrayList<String> display = new ArrayList<>(); // 保存 ListView 使用的显示字符串。
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject r = rows.getJSONObject(i); // 每条记录包含 id、name、score。
                    display.add((i + 1) + ". " + r.getString("name") + "    "
                            + r.getInt("score") + " 分"); // i 从 0 开始，显示名次从 1 开始。
                }
                runOnUiThread(() -> { // 网络线程不能直接操作 Android 的列表控件。
                    if (destroyed) return; // 不更新已销毁页面。
                    busy = false; // 本轮查询完成，允许新操作。
                    ((ListView) findViewById(R.id.cloud_list)).setAdapter(
                            new ArrayAdapter<String>(this,
                                    android.R.layout.simple_list_item_1, display)); // 将文本绑定到列表。
                    status.setText(mode.label + " · 网络榜单 · " + rows.length() + " 条（最多 100 条）"); // 100 条上限由服务端截取。
                });
            } catch (Exception e) {
                failure(e); // 连接、HTTP 状态码、JSON 格式错误均使用统一失败出口。
            }
        });
    }

    /** 上传前先读取本地榜单，让用户明确选择要提交的一条；本方法本身不上传。 */
    private void choose() {
        if (busy) return; // 查询或上传期间不重复打开选择流程。
        busy = true;
        worker.execute(() -> { // SQLite 读取也属于 I/O，同样移到后台。
            try (ScoreRecordDao dao = new SqliteScoreRecordDao(this)) { // 复用实验四 DAO，自动关闭。
                List<ScoreRecord> rows = dao.getAllRecords(mode); // 仅提供当前难度的本地成绩。
                String[] titles = new String[rows.size()]; // 弹窗显示文本与 rows 下标一一对应。
                for (int i = 0; i < rows.size(); i++)
                    titles[i] = rows.get(i).name + " · " + rows.get(i).score + " 分";
                runOnUiThread(() -> { // 弹窗属于界面，必须在主线程创建。
                    if (destroyed) return;
                    busy = false; // 数据已读完，等待用户决定是否上传。
                    if (rows.isEmpty()) {
                        status.setText("本地暂无该难度成绩，请先完成一局并保存");
                        return; // 没有记录则无需创建空弹窗。
                    }
                    picker = new AlertDialog.Builder(this)
                            .setTitle("选择一条成绩上传到服务器")
                            .setItems(titles, (d, index) -> upload(rows.get(index))) // 用选中下标取原记录。
                            .setNegativeButton("取消", null) // 取消不会发送请求。
                            .show(); // 创建并立即显示选择弹窗。
                });
            } catch (Exception e) {
                failure(e); // 本地数据库读取失败也能恢复 busy 并展示提示。
            }
        });
    }

    private static String enc(String v) throws Exception {
        // 例如姓名中的 & 必须编码成 %26，否则服务端会把它误认为下一个字段的分隔符。
        return URLEncoder.encode(v, "UTF-8");
    }

    /** 上传选中的原记录，保留原 UUID，让重复请求可以在服务器按 ID 去重。 */
    private void upload(ScoreRecord r) {
        if (busy) return; // 防止短时间重复触发上传任务。
        busy = true;
        status.setText("正在上传…");
        worker.execute(() -> {
            try {
                // 使用表单格式而非 JSON；name 和 id 先编码，score/难度为受控值。
                request("id=" + enc(r.id) + "&name=" + enc(r.name) + "&score=" + r.score
                        + "&difficulty=" + r.difficulty.name()); // 非 null 触发 request 的 POST 分支。
                runOnUiThread(() -> {
                    if (destroyed) return;
                    busy = false; // refresh 入口检查 busy，所以必须先恢复为 false。
                    Toast.makeText(this, "上传成功", Toast.LENGTH_SHORT).show();
                    refresh(); // 重新 GET，获得服务器排序后的真实榜单，而非手工插入一行。
                });
            } catch (Exception e) {
                failure(e); // 失败后保留本地原记录，用户可再次选择上传。
            }
        });
    }

    protected void onDestroy() {
        destroyed = true; // 先标记销毁，让后台任务/主线程回调停止后续处理。
        if (picker != null) picker.dismiss(); // 关闭依附当前 Activity 的选择弹窗。
        HttpURLConnection c = connection; // 读取 volatile 引用到局部变量，供本次清理使用。
        if (c != null) c.disconnect(); // 主动断开仍在进行的请求。
        worker.shutdownNow(); // 拒绝新任务、移除等待任务并请求中断当前工作线程。
        super.onDestroy(); // 最后执行父类生命周期清理。
    }
}
