import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import com.sun.net.httpserver.*;

/** Standalone Java 17 server. No Android classes or third-party dependencies. */
public final class AircraftServer {
    private static final Map<String,Peer> waiting=new HashMap<>();
    private static final Semaphore slots=new Semaphore(64);
    private static final Properties ranks=new Properties();
    private static Path data;
    private static boolean difficulty(String d){return Set.of("EASY","NORMAL","HARD").contains(d);}
    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b=new ByteArrayOutputStream(); int c;
        while((c=in.read())!=-1){if(c==10)return b.toString(StandardCharsets.UTF_8);if(b.size()>=256)throw new IOException("frame too large");b.write(c);}
        return null;
    }
    private static final class Peer {
        final Socket socket; final PrintWriter out; String mode; Room room; int index,score; boolean dead;
        Peer(Socket s)throws IOException{socket=s;out=new PrintWriter(new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8),true);}
        synchronized void send(String s){out.println(s);}
        void close(){try{socket.close();}catch(IOException ignored){}}
    }
    private static final class Room {
        final Peer[] players; boolean ended;
        Room(Peer a,Peer b){players=new Peer[]{a,b};a.room=b.room=this;a.index=0;b.index=1;}
        synchronized void start(){players[0].send("START\t0");players[1].send("START\t1");}
        synchronized void update(Peer p,int score,boolean dead)throws IOException {
            if(ended)return;
            if(score<p.score || (p.dead && (score!=p.score || !dead)))throw new IOException("invalid transition");
            p.score=score;p.dead=dead;
            broadcast("STATE\t"+players[0].score+"\t"+players[1].score+"\t"+(players[0].dead?1:0)+"\t"+(players[1].dead?1:0));
            if(players[0].dead&&players[1].dead){ended=true;broadcast("RESULT\t"+players[0].score+"\t"+players[1].score+"\t"+(players[0].score==players[1].score?-1:players[0].score>players[1].score?0:1));}
        }
        void broadcast(String s){for(Peer p:players)p.send(s);}
        synchronized void leave(){if(!ended){ended=true;broadcast("ABORT\t对方断线，对战取消");for(Peer p:players)p.close();}}
    }
    private static void serve(Socket s){Peer p=null;try{
        s.setSoTimeout(15000);s.setTcpNoDelay(true);p=new Peer(s);String hello=line(s.getInputStream());
        if(hello==null) return;String[] h=hello.split("\t",-1);
        if(h.length!=2||!h[0].equals("JOIN")||!difficulty(h[1]))throw new IOException("invalid JOIN");
        p.mode=h[1];
        synchronized(waiting){Peer other=waiting.remove(p.mode);if(other==null){waiting.put(p.mode,p);p.send("WAIT");}else{Room r=new Room(other,p);r.start();}}
        String frame;while((frame=line(s.getInputStream()))!=null){
            if(frame.equals("PING")){p.send("PONG");continue;}
            String[] a=frame.split("\t",-1);
            if(a.length!=3||!a[0].equals("UPDATE")||p.room==null||!(a[2].equals("0")||a[2].equals("1")))throw new IOException("invalid UPDATE");
            int score=Integer.parseInt(a[1]);if(score<0)throw new IOException("negative score");p.room.update(p,score,a[2].equals("1"));
        }
    }catch(Exception ignored){}finally{if(p!=null){synchronized(waiting){waiting.remove(p.mode,p);}if(p.room!=null)p.room.leave();p.close();}else try{s.close();}catch(IOException ignored){}slots.release();}}
    private static String json(String value){StringBuilder b=new StringBuilder("\"");for(char c:value.toCharArray()){if(c=='"'||c=='\\')b.append('\\').append(c);else if(c<32)b.append(String.format("\\u%04x",(int)c));else b.append(c);}return b.append('"').toString();}
    private static Map<String,String> form(String text){Map<String,String> m=new HashMap<>();for(String part:text.split("&")){String[] a=part.split("=",2);if(a.length==2)m.put(URLDecoder.decode(a[0],StandardCharsets.UTF_8),URLDecoder.decode(a[1],StandardCharsets.UTF_8));}return m;}
    private static void reply(HttpExchange e,int status,String body)throws IOException{byte[] bytes=body.getBytes(StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");e.sendResponseHeaders(status,bytes.length);try(OutputStream out=e.getResponseBody()){out.write(bytes);}}
    private static synchronized String getRanks(String mode){List<String[]> rows=new ArrayList<>();for(String id:ranks.stringPropertyNames()){String[] r=ranks.getProperty(id).split("\t",-1);if(r[0].equals(mode))rows.add(new String[]{id,r[1],r[2]});}rows.sort(Comparator.<String[]>comparingInt(r->Integer.parseInt(r[2])).reversed().thenComparing(r->r[0]));StringJoiner j=new StringJoiner(",","[","]");for(String[] r:rows.subList(0,Math.min(100,rows.size())))j.add("{\"id\":"+json(r[0])+",\"name\":"+json(r[1])+",\"score\":"+r[2]+"}");return j.toString();}
    private static synchronized void add(Map<String,String> m)throws IOException{
        String id=m.get("id"),name=m.get("name"),mode=m.get("difficulty");int score=Integer.parseInt(m.get("score"));
        UUID.fromString(id);
        if(!difficulty(mode)||name==null||name.trim().isEmpty()||name.length()>20||name.chars().anyMatch(c->c<32)||score<0)throw new IllegalArgumentException();
        if(ranks.containsKey(id)){if(!ranks.getProperty(id).equals(mode+"\t"+name+"\t"+score))throw new IllegalArgumentException();return;}
        if(ranks.size()>=10000)throw new IOException("capacity");
        Properties next=new Properties();next.putAll(ranks);next.setProperty(id,mode+"\t"+name+"\t"+score);
        Path tmp=Files.createTempFile(data.getParent(),"ranks-",".tmp");try{try(OutputStream out=Files.newOutputStream(tmp)){next.store(out,"AircraftWar network ranks");}Files.move(tmp,data,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);ranks.clear();ranks.putAll(next);}finally{Files.deleteIfExists(tmp);}
    }
    public static void main(String[] args)throws Exception{
        String bind=args.length>0?args[0]:"127.0.0.1";int tcp=args.length>1?Integer.parseInt(args[1]):8888,http=args.length>2?Integer.parseInt(args[2]):8080;
        data=Path.of(args.length>3?args[3]:"server-data/ranks.properties").toAbsolutePath();Files.createDirectories(data.getParent());if(Files.exists(data))try(InputStream in=Files.newInputStream(data)){ranks.load(in);}
        HttpServer hs=HttpServer.create(new InetSocketAddress(bind,http),32);hs.setExecutor(Executors.newFixedThreadPool(4));
        hs.createContext("/api/ranks",e->{try{
            if(!e.getRequestURI().getPath().equals("/api/ranks")){reply(e,404,"{}");return;}
            if(e.getRequestMethod().equals("GET")){String mode=form(Objects.toString(e.getRequestURI().getRawQuery(),"")).getOrDefault("difficulty","EASY");if(!difficulty(mode))throw new IllegalArgumentException();reply(e,200,getRanks(mode));}
            else if(e.getRequestMethod().equals("POST")){byte[] b=e.getRequestBody().readNBytes(4097);if(b.length>4096){reply(e,413,"{}");return;}add(form(new String(b,StandardCharsets.UTF_8)));reply(e,200,"{\"ok\":true}");}
            else reply(e,405,"{}");
        }catch(IllegalArgumentException|NullPointerException ex){reply(e,400,"{\"error\":\"invalid record\"}");}catch(Exception ex){reply(e,500,"{\"error\":\"storage failure\"}");}finally{e.close();}});hs.start();
        try(ServerSocket server=new ServerSocket()){server.bind(new InetSocketAddress(bind,tcp));System.out.println("READY TCP="+tcp+" HTTP="+http+" bind="+bind);while(true){Socket s=server.accept();if(slots.tryAcquire())new Thread(()->serve(s),"peer").start();else s.close();}}
    }
}
