package edu.hitsz.aircraftwar;
import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.widget.*;
public final class NetworkActivity extends Activity {
    public void onCreate(Bundle state){super.onCreate(state);setContentView(R.layout.activity_network);
        EditText host=findViewById(R.id.server_host),tcp=findViewById(R.id.server_tcp),http=findViewById(R.id.server_http);
        android.content.SharedPreferences prefs=getSharedPreferences("network",MODE_PRIVATE);
        host.setText(prefs.getString("host","10.0.2.2"));tcp.setText(prefs.getString("tcp","8888"));http.setText(prefs.getString("http","8080"));
        Spinner mode=findViewById(R.id.network_mode);mode.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"简单","普通","困难"}));
        android.view.View.OnClickListener start=v->{try{
            String address=host.getText().toString().trim();if(!address.matches("[A-Za-z0-9.-]+"))throw new IllegalArgumentException();
            int t=Integer.parseInt(tcp.getText().toString()),h=Integer.parseInt(http.getText().toString());if(t<1||t>65535||h<1||h>65535)throw new IllegalArgumentException();
            prefs.edit().putString("host",address).putString("tcp",""+t).putString("http",""+h).apply();
            Intent i=new Intent(this,v.getId()==R.id.network_join?GameActivity.class:CloudActivity.class);
            i.putExtra("host",address).putExtra("tcp",t).putExtra("http",h).putExtra("difficulty",Difficulty.values()[mode.getSelectedItemPosition()].name()).putExtra("music_enabled",getIntent().getBooleanExtra("music_enabled",true));startActivity(i);
        }catch(IllegalArgumentException e){Toast.makeText(this,"请输入主机名或 IPv4 地址，端口须为 1–65535",Toast.LENGTH_LONG).show();}};
        findViewById(R.id.network_join).setOnClickListener(start);findViewById(R.id.network_cloud).setOnClickListener(start);findViewById(R.id.network_back).setOnClickListener(v->finish());
    }
}
