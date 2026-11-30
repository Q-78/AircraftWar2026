package edu.hitsz.aircraftwar;
import android.app.*;
import android.content.Intent;
import android.os.*;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.lang.reflect.Field;
import edu.hitsz.aircraftwar.rank.*;

public final class RankDeviceChecks extends Instrumentation {
    private String phase; private int checks;
    public void onCreate(Bundle args) { super.onCreate(args); phase=args.getString("phase","write"); start(); }
    private void check(boolean b,String label) { if(!b)throw new AssertionError(label); checks++; android.util.Log.i("AWRankTest","PASS "+label); }
    private void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
        for(int i=0;i<100;i++) { final boolean[] done={false}; runOnMainSync(()->done[0]=condition.getAsBoolean()); if(done[0])return; Thread.sleep(50); } throw new AssertionError("UI wait timed out");
    }
    private Object field(RankActivity a, String name) throws Exception { Field f=RankActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(a); }
    private AlertDialog dialog(RankActivity a) throws Exception { return (AlertDialog)field(a,"dialog"); }
    private boolean uiContains(RankActivity a,String id) { for(int i=0;i<adapter(a).getCount();i++)if(adapter(a).getItem(i).id.equals(id))return true;return false; }
    private int position(RankActivity a,String id) { for(int i=0;i<adapter(a).getCount();i++)if(adapter(a).getItem(i).id.equals(id))return i;throw new AssertionError("missing fixture "+id); }
    private void cleanupFixtures(ScoreRecordDao dao) throws Exception {
        // Only reserved fixture IDs; never clear the table or delete by player name.
        for(String suffix:new String[]{"first","second","hard","view1","view2","view3","persist"})dao.deleteRecord("lab4-test-"+suffix);
    }
    private RankAdapter adapter(RankActivity a) { return (RankAdapter)((ListView)a.findViewById(R.id.rank_list)).getAdapter(); }
    private ScoreRecord record(String id,String name,int score,long time,Difficulty d) { return new ScoreRecord("lab4-test-"+id,name,score,time,d); }
    private boolean contains(ScoreRecordDao dao,String id) throws Exception { for(Difficulty d:Difficulty.values()) for(ScoreRecord r:dao.getAllRecords(d)) if(r.id.equals(id))return true; return false; }
    private void contract(ScoreRecordDao dao) throws Exception {
        cleanupFixtures(dao);
        ScoreRecord first=record("first","同名, O'Neil",90,1,Difficulty.EASY), second=record("second","同名, O'Neil",90,2,Difficulty.EASY);
        dao.addRecord(second);dao.addRecord(first);dao.addRecord(first);dao.addRecord(record("hard","困难",999,1,Difficulty.HARD));
        List<ScoreRecord> own=new ArrayList<>();for(ScoreRecord r:dao.getAllRecords(Difficulty.EASY))if(r.id.startsWith("lab4-test-"))own.add(r);
        check(own.size()==2,"duplicate ID idempotent and difficulty filter");check(own.get(0).id.equals(first.id),"tie order time then ID");check(own.get(0).name.equals("同名, O'Neil"),"Chinese comma apostrophe roundtrip");
        dao.deleteRecord(first.id);check(!contains(dao,first.id)&&contains(dao,second.id),"delete exact ID keeps same-name peer");
        dao.deleteRecord("' OR 1=1 --");check(contains(dao,second.id),"parameterized delete");
        dao.deleteRecord(second.id);dao.deleteRecord("lab4-test-hard");dao.close();
    }
    private void snap(String name) throws Exception { android.graphics.Bitmap b=getUiAutomation().takeScreenshot();try(java.io.FileOutputStream f=new java.io.FileOutputStream(new java.io.File(getTargetContext().getExternalFilesDir(null),name+".png"))){b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f);}b.recycle(); }
    public void onStart() {
        Bundle result=new Bundle();
        try {
            if(phase.equals("write")) {
                contract(new FileScoreRecordDao(getTargetContext()));contract(new SqliteScoreRecordDao(getTargetContext()));
                boolean rejected=false;try {record("bad"," ",0,0,Difficulty.EASY);}catch(IllegalArgumentException e){rejected=true;}check(rejected,"blank name rejected");
                rejected=false;try {record("bad","名字",-1,0,Difficulty.EASY);}catch(IllegalArgumentException e){rejected=true;}check(rejected,"negative score rejected");
                MainActivity menu=(MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                ActivityMonitor monitor=addMonitor(RankActivity.class.getName(),null,false);
                runOnMainSync(()->menu.findViewById(R.id.open_rank).performClick());
                RankActivity a=(RankActivity)waitForMonitorWithTimeout(monitor,5000);removeMonitor(monitor);check(a!=null,"menu opens leaderboard");
                waitFor(()->!((TextView)a.findViewById(R.id.rank_status)).getText().toString().contains("正在"));
                runOnMainSync(()->a.findViewById(R.id.rank_add).performClick());AlertDialog form=dialog(a);
                final String uiId=(String)field(a,"draftId");
                runOnMainSync(()->{((EditText)form.findViewById(R.id.entry_name)).setText("");((EditText)form.findViewById(R.id.entry_score)).setText("42");form.getButton(-1).performClick();});
                check(form.isShowing(),"invalid form stays open");
                runOnMainSync(()->{((EditText)form.findViewById(R.id.entry_name)).setText("验收记录");form.getButton(-1).performClick();});
                waitFor(()->!form.isShowing()&&uiContains(a,uiId));
                try(ScoreRecordDao saved=new SqliteScoreRecordDao(getTargetContext())) { check(contains(saved,uiId),"form saves and adapter refreshes"); }
                SqliteScoreRecordDao dao=new SqliteScoreRecordDao(getTargetContext());dao.deleteRecord(uiId);
                dao.addRecord(record("view1","胡欢欢",980,1700000000000L,Difficulty.EASY));dao.addRecord(record("view2","李烨萍",865,1700000001000L,Difficulty.EASY));dao.addRecord(record("view3","张伟",742,1700000002000L,Difficulty.EASY));
                runOnMainSync(()->a.findViewById(R.id.rank_retry).performClick());waitFor(()->uiContains(a,"lab4-test-view1")&&uiContains(a,"lab4-test-view2")&&uiContains(a,"lab4-test-view3"));Thread.sleep(200);snap("lab4-ranking");
                runOnMainSync(()->{
                    RankAdapter ad=adapter(a);View row=ad.getView(0,null,(ListView)a.findViewById(R.id.rank_list));
                    check(((android.graphics.drawable.ColorDrawable)row.getBackground()).getColor()==android.graphics.Color.rgb(255,241,194),"first rank highlight");
                    ad.getView(1,row,(ListView)a.findViewById(R.id.rank_list));check(((android.graphics.drawable.ColorDrawable)row.getBackground()).getColor()==android.graphics.Color.WHITE,"recycled row clears highlight");
                    ad.getView(position(a,"lab4-test-view2"),row,(ListView)a.findViewById(R.id.rank_list));
                    row.findViewById(R.id.rank_delete).performClick();
                });Thread.sleep(200);snap("lab4-delete-confirm");
                // Invoke the actual dialog button on the UI thread; text searches can match a row instead.
                AlertDialog confirm=(AlertDialog)field(a,"deleteDialog");
                check(confirm!=null,"delete confirmation exists");
                runOnMainSync(()->{check(confirm.isShowing(),"delete confirmation visible");confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();});
                check(contains(dao,"lab4-test-view2"),"cancel preserves record");
                runOnMainSync(()->{RankAdapter ad=adapter(a);ad.getView(position(a,"lab4-test-view2"),null,(ListView)a.findViewById(R.id.rank_list)).findViewById(R.id.rank_delete).performClick();});
                AlertDialog confirmed=(AlertDialog)field(a,"deleteDialog");
                runOnMainSync(()->confirmed.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
                waitFor(()->!uiContains(a,"lab4-test-view2"));check(!contains(dao,"lab4-test-view2")&&contains(dao,"lab4-test-view1"),"recycled delete removes bound record");
                runOnMainSync(a::finish);Thread.sleep(500);
                ActivityMonitor gm=addMonitor(GameActivity.class.getName(),null,false);runOnMainSync(()->menu.findViewById(R.id.easy).performClick());GameActivity game=(GameActivity)waitForMonitorWithTimeout(gm,5000);removeMonitor(gm);check(game!=null,"menu opens game");
                Field gf=GameActivity.class.getDeclaredField("game");gf.setAccessible(true);BaseGame view=(BaseGame)gf.get(game);Thread.sleep(500);
                runOnMainSync(()->{view.pause();view.world.score=123;view.world.hero.hp=0;view.world.update(.04f);view.resume();});
                waitFor(()->game.findViewById(R.id.save_score).getVisibility()==View.VISIBLE);
                ActivityMonitor rm=addMonitor(RankActivity.class.getName(),null,false);runOnMainSync(()->game.findViewById(R.id.save_score).performClick());RankActivity scorePage=(RankActivity)waitForMonitorWithTimeout(rm,5000);removeMonitor(rm);check(scorePage!=null,"gameover opens leaderboard");AlertDialog scoreDialog=dialog(scorePage);
                check(((EditText)scoreDialog.findViewById(R.id.entry_score)).getText().toString().equals("123")&&!scoreDialog.findViewById(R.id.entry_score).isEnabled(),"gameover passes fixed score");
                runOnMainSync(()->scoreDialog.getButton(-2).performClick());runOnMainSync(scorePage::finish);runOnMainSync(menu::finish);
                dao.deleteRecord("lab4-test-view1");dao.deleteRecord("lab4-test-view3");
                dao.addRecord(record("persist","跨进程保存",321,4,Difficulty.NORMAL));dao.close();
                FileScoreRecordDao file=new FileScoreRecordDao(getTargetContext());file.addRecord(record("persist","跨进程保存",321,4,Difficulty.NORMAL));file.close();
            } else {
                for(ScoreRecordDao dao:Arrays.asList(new SqliteScoreRecordDao(getTargetContext()),new FileScoreRecordDao(getTargetContext()))) {
                    check(contains(dao,"lab4-test-persist"),"survives force-stop and process restart");check(!contains(dao,"lab4-test-first"),"deletion survives restart");dao.deleteRecord("lab4-test-persist");dao.close();
                }
            }
            result.putString("stream","PASS "+checks+" rank assertions ("+phase+")\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable e){android.util.Log.e("AWRankTest","FAILED",e);result.putString("stream","FAIL "+e+"\n");finish(Activity.RESULT_CANCELED,result);}
    }
}
