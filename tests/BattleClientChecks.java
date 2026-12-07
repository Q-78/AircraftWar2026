import edu.hitsz.aircraftwar.net.BattleClient;
import java.util.concurrent.*;
public final class BattleClientChecks {
    private static String take(BlockingQueue<String> q)throws Exception{String s=q.poll(5,TimeUnit.SECONDS);if(s==null)throw new AssertionError("timeout");return s;}
    private static void expect(BlockingQueue<String> q,String s)throws Exception{String got=take(q);if(!got.equals(s))throw new AssertionError(got+" != "+s);}
    public static void main(String[] args)throws Exception{
        int port=Integer.parseInt(args[0]);BlockingQueue<String>a=new LinkedBlockingQueue<>(),b=new LinkedBlockingQueue<>();
        try(BattleClient first=new BattleClient("127.0.0.1",port,"HARD",a::add)){
            expect(a,"WAIT");
            try(BattleClient second=new BattleClient("127.0.0.1",port,"HARD",b::add)){
                expect(a,"START\t0");expect(b,"START\t1");first.update(7,true);
                expect(a,"STATE\t7\t0\t1\t0");expect(b,"STATE\t7\t0\t1\t0");second.update(8,true);
                expect(a,"STATE\t7\t8\t1\t1");expect(b,"STATE\t7\t8\t1\t1");
                expect(a,"RESULT\t7\t8\t1");expect(b,"RESULT\t7\t8\t1");
            }
        }
        System.out.println("PASS 9 production BattleClient transport assertions (JVM, no Android UI)");
    }
}
