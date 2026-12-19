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
            writer=new Thread(()->{try{
                long nextPing=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
                while(!closed){
                    String s=outgoing.poll(Math.max(0,nextPing-System.nanoTime()),TimeUnit.NANOSECONDS);
                    if(s!=null)out.println(s);
                    // Heartbeats must run even when POSE traffic keeps the queue busy.
                    if(System.nanoTime()>=nextPing){out.println("PING");nextPing=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);}
                    if(out.checkError())throw new IOException();
                }
            }catch(Exception e){abort("发送失败，请返回重连");}},"BattleWriter");writer.start();
            InputStream in=socket.getInputStream();ByteArrayOutputStream frame=new ByteArrayOutputStream();int c;
            boolean welcomed=false;
            while(!closed&&(c=in.read())!=-1){if(c==10){
                String message=frame.toString("UTF-8");frame.reset();
                if(!welcomed){
                    if(!message.equals("WELCOME\t2")){abort("服务器不支持当前双飞机协议，请更新服务端或检查服务器地址");return;}
                    welcomed=true;
                }else receive.accept(message);
            }else{if(frame.size()>1024)throw new IOException();frame.write(c);}}
            abort("服务器已关闭连接，请返回重连");
        }catch(SocketTimeoutException e){abort(socket.isConnected()?"服务器 15 秒未回应，请检查网络或服务端":"连接服务器超时，请检查地址和端口");}
        catch(Exception e){abort("无法连接服务器，请检查地址、端口和服务端是否运行");}finally{close();}},"BattleReader");reader.start();
    }
    private synchronized void abort(String reason){if(closed)return;close();callback.accept("ABORT\t"+reason);}
    private void enqueue(String frame){if(!closed&&!outgoing.offer(frame))abort("发送队列已满，请返回重试");}
    public void update(int score,boolean dead){enqueue("UPDATE\t"+score+"\t"+(dead?1:0));}
    public void updateHero(float x,float y,int hp){enqueue("POSE\t"+x+"\t"+y+"\t"+hp);}
    public synchronized void close(){closed=true;try{socket.close();}catch(IOException ignored){}if(writer!=null)writer.interrupt();}
}
