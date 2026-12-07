package edu.hitsz.aircraftwar.net;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.Consumer;
/** Socket reader and serialized bounded writer; callbacks are delivered on the reader thread. */
public final class BattleClient implements AutoCloseable {
    private final Socket socket=new Socket();
    private final ArrayBlockingQueue<String> outgoing=new ArrayBlockingQueue<>(64);
    private volatile boolean closed;
    private final Consumer<String> callback;
    private Thread reader,writer;
    public BattleClient(String host,int port,String difficulty,Consumer<String> receive){
        callback=receive;
        reader=new Thread(()->{try{
            socket.connect(new InetSocketAddress(host,port),5000);socket.setSoTimeout(15000);socket.setTcpNoDelay(true);
            PrintWriter out=new PrintWriter(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8),true);
            out.println("JOIN\t"+difficulty);
            writer=new Thread(()->{try{while(!closed){String s=outgoing.poll(3,TimeUnit.SECONDS);out.println(s==null?"PING":s);if(out.checkError())throw new IOException();}}catch(Exception e){if(!closed)receive.accept("ABORT\t发送失败，请返回重连");close();}},"BattleWriter");writer.start();
            InputStream in=socket.getInputStream();ByteArrayOutputStream frame=new ByteArrayOutputStream();int c;
            while(!closed&&(c=in.read())!=-1){if(c==10){receive.accept(frame.toString("UTF-8"));frame.reset();}else{if(frame.size()>1024)throw new IOException();frame.write(c);}}
            if(!closed)receive.accept("ABORT\t连接已关闭，请返回重连");
        }catch(Exception e){if(!closed)receive.accept("ABORT\t连接失败或超时，请检查服务器地址");}finally{close();}},"BattleReader");reader.start();
    }
    public void update(int score,boolean dead){if(!closed&&!outgoing.offer("UPDATE\t"+score+"\t"+(dead?1:0))){callback.accept("ABORT\t发送队列已满，请返回重试");close();}}
    public void close(){closed=true;try{socket.close();}catch(IOException ignored){}if(writer!=null)writer.interrupt();}
}
