package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;
import edu.hitsz.aircraftwar.music.GameAudio;

public final class GameActivity extends Activity {
    public static final String EXTRA_DIFFICULTY = "difficulty", EXTRA_MUSIC = "music_enabled";
    private BaseGame game;
    private GameAudio audio;
    private edu.hitsz.aircraftwar.net.BattleClient battle;
    private boolean online, matched, finished, resumed;
    private int player;
    private int sentScore=-1; private boolean sentDead;
    private long lastPose;
    private android.widget.TextView battleStatus;
    private void message(String line) {
        if(isDestroyed() || finished)return;
        if(!line.startsWith("POSE\t")&&!line.equals("PONG"))Log.i("AWNetwork",line);
        try {
            String[] a=line.split("\\t",-1);
            if(a[0].equals("WAIT")) battleStatus.setText("等待同难度的另一位玩家…");
            else if(a[0].equals("START")) {player=Integer.parseInt(a[1]);game.startBattle(player);matched=true;battleStatus.setText("对战开始 · 我的分数 0 · 对方 0");if(resumed){audio.resume();game.resume();}}
            else if(a[0].equals("POSE") && Integer.parseInt(a[1])!=player) {game.updateOpponent(Float.parseFloat(a[2]),Float.parseFloat(a[3]),Integer.parseInt(a[4]));}
            else if(a[0].equals("STATE")) {int own=Integer.parseInt(a[1+player]),other=Integer.parseInt(a[2-player]);battleStatus.setText("我的分数 "+own+" · 对方 "+other+(a[3+player].equals("1")?"\n你已结束，等待对方…":""));}
            else if(a[0].equals("RESULT")) {int own=Integer.parseInt(a[1+player]),other=Integer.parseInt(a[2-player]);finished=true;game.pause();audio.pause();battle.close();battleStatus.setText("对战结束 · 我 "+own+" : 对方 "+other+"\n"+(Integer.parseInt(a[3])==-1?"平局":Integer.parseInt(a[3])==player?"你获胜":"对方获胜"));findViewById(R.id.save_score).setVisibility(android.view.View.VISIBLE);}
            else if(a[0].equals("ABORT")) {finished=true;game.pause();audio.pause();if(battle!=null)battle.close();battleStatus.setText(a.length>1?a[1]:"连接中断，请返回重试");}
        } catch(RuntimeException e) {finished=true;game.pause();audio.pause();if(battle!=null)battle.close();battleStatus.setText("协议错误，请返回重试");}
    }
    private final String recordId=java.util.UUID.randomUUID().toString();
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Difficulty difficulty = Difficulty.parse(getIntent().getStringExtra(EXTRA_DIFFICULTY));
        boolean music = getIntent().getBooleanExtra(EXTRA_MUSIC, true);
        online=getIntent().hasExtra("host");
        audio = new GameAudio(this, music);
        game = new BaseGame(this, difficulty, event -> {
            audio.onEvent(event);
            if(event==GameWorld.Event.GAME_OVER) runOnUiThread(() -> {
                if(!online && !isFinishing() && !isDestroyed()) findViewById(R.id.save_score).setVisibility(android.view.View.VISIBLE);
            });
        });
        setContentView(R.layout.activity_game);
        getWindow().getInsetsController().setSystemBarsAppearance(0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        ((android.widget.FrameLayout) findViewById(R.id.game_container)).addView(game, 0);
        findViewById(R.id.back_menu).setOnClickListener(v -> finish());
        findViewById(R.id.save_score).setOnClickListener(v -> {
            startActivity(new android.content.Intent(this,RankActivity.class).putExtra("difficulty",difficulty.name())
                    .putExtra("score",game.world.score).putExtra("record_id",recordId)); finish();
        });
        battleStatus=findViewById(R.id.battle_status);
        if(online){game.waitForOpponent();battleStatus.setVisibility(android.view.View.VISIBLE);battleStatus.setText("正在连接…");
            Log.i("AWNetwork","CONNECT "+getIntent().getStringExtra("host")+":"+getIntent().getIntExtra("tcp",8888));
            battle=new edu.hitsz.aircraftwar.net.BattleClient(getIntent().getStringExtra("host"),getIntent().getIntExtra("tcp",8888),difficulty.name(),line->runOnUiThread(()->message(line)));
            game.snapshotListener=(score,over,x,y,hp)->{
                long now=android.os.SystemClock.elapsedRealtime();
                if(now-lastPose>=100 || over!=sentDead){lastPose=now;battle.updateHero(x,y,hp);}
                if(score!=sentScore || over!=sentDead){sentScore=score;sentDead=over;battle.update(score,over);}
            };
        }
        Log.i("AWGame", "created difficulty=" + difficulty + " music=" + music +
                " max=" + difficulty.maxEnemies + " spawn=" + difficulty.spawnCycle);
    }
    @Override protected void onResume() { super.onResume(); resumed=true; if(!finished){game.resume();if(!online || matched)audio.resume();} }
    @Override protected void onPause() { resumed=false; game.pause(); audio.pause(); if(online&&!finished){Log.i("AWNetwork","CLOSE activity paused, finishing="+isFinishing());finished=true;battle.close();battleStatus.setText("已离开对战，请返回大厅重新匹配");} super.onPause(); }
    @Override protected void onDestroy() { game.pause(); if(battle!=null)battle.close(); audio.release(); super.onDestroy(); }
}
