package edu.hitsz.aircraftwar;
import android.app.*;
import android.os.Bundle;
import android.widget.*;
import edu.hitsz.aircraftwar.rank.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** HTTP leaderboard: explicit upload of a chosen local record; no automatic data upload. */
public final class CloudActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean destroyed; private volatile HttpURLConnection connection;
    private Difficulty mode; private String endpoint; private TextView status;
    private boolean busy; private AlertDialog picker;
    public void onCreate(Bundle b){super.onCreate(b);setContentView(R.layout.activity_cloud);
        mode=Difficulty.parse(getIntent().getStringExtra("difficulty"));endpoint="http://"+getIntent().getStringExtra("host")+":"+getIntent().getIntExtra("http",8080)+"/api/ranks";
        status=findViewById(R.id.cloud_status);findViewById(R.id.cloud_refresh).setOnClickListener(v->refresh());findViewById(R.id.cloud_upload).setOnClickListener(v->choose());findViewById(R.id.cloud_back).setOnClickListener(v->finish());refresh();
    }
    private String request(String body)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(endpoint+"?difficulty="+mode.name()).openConnection();connection=c;
        try{if(destroyed)throw new IOException();c.setConnectTimeout(5000);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);
            if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=utf-8");byte[] bytes=body.getBytes("UTF-8");c.setFixedLengthStreamingMode(bytes.length);try(OutputStream out=c.getOutputStream()){out.write(bytes);}}
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] bytes=new byte[2048];int n;while((n=in.read(bytes))!=-1){if(out.size()+n>131072)throw new IOException("响应过大");out.write(bytes,0,n);}return out.toString("UTF-8");}
        }finally{c.disconnect();connection=null;}
    }
    private void failure(Exception e){runOnUiThread(()->{if(destroyed)return;busy=false;status.setText("请求失败，本地记录未改变；请检查服务器后重试（"+e.getMessage()+"）");});}
    private void refresh(){if(busy)return;busy=true;status.setText("正在读取网络榜单…");worker.execute(()->{try{
        JSONArray rows=new JSONArray(request(null));ArrayList<String> display=new ArrayList<>();for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);display.add((i+1)+". "+r.getString("name")+"    "+r.getInt("score")+" 分");}
        runOnUiThread(()->{if(destroyed)return;busy=false;((ListView)findViewById(R.id.cloud_list)).setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,display));status.setText(mode.label+" · 网络榜单 · "+rows.length()+" 条（最多 100 条）");});
    }catch(Exception e){failure(e);}});}
    private void choose(){if(busy)return;busy=true;worker.execute(()->{try(ScoreRecordDao dao=new SqliteScoreRecordDao(this)){
        List<ScoreRecord> rows=dao.getAllRecords(mode);String[] titles=new String[rows.size()];for(int i=0;i<rows.size();i++)titles[i]=rows.get(i).name+" · "+rows.get(i).score+" 分";
        runOnUiThread(()->{if(destroyed)return;busy=false;if(rows.isEmpty()){status.setText("本地暂无该难度成绩，请先完成一局并保存");return;}
            picker=new AlertDialog.Builder(this).setTitle("选择一条成绩上传到服务器").setItems(titles,(d,index)->upload(rows.get(index))).setNegativeButton("取消",null).show();});
    }catch(Exception e){failure(e);}});}
    private static String enc(String v)throws Exception{return URLEncoder.encode(v,"UTF-8");}
    private void upload(ScoreRecord r){if(busy)return;busy=true;status.setText("正在上传…");worker.execute(()->{try{request("id="+enc(r.id)+"&name="+enc(r.name)+"&score="+r.score+"&difficulty="+r.difficulty.name());runOnUiThread(()->{if(destroyed)return;busy=false;Toast.makeText(this,"上传成功",Toast.LENGTH_SHORT).show();refresh();});}catch(Exception e){failure(e);}});}
    protected void onDestroy(){destroyed=true;if(picker!=null)picker.dismiss();HttpURLConnection c=connection;if(c!=null)c.disconnect();worker.shutdownNow();super.onDestroy();}
}
