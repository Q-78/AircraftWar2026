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
    private final String recordId=java.util.UUID.randomUUID().toString();
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Difficulty difficulty = Difficulty.parse(getIntent().getStringExtra(EXTRA_DIFFICULTY));
        boolean music = getIntent().getBooleanExtra(EXTRA_MUSIC, true);
        audio = new GameAudio(this, music);
        game = new BaseGame(this, difficulty, event -> {
            audio.onEvent(event);
            if(event==GameWorld.Event.GAME_OVER) runOnUiThread(() -> {
                if(!isFinishing() && !isDestroyed()) findViewById(R.id.save_score).setVisibility(android.view.View.VISIBLE);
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
        Log.i("AWGame", "created difficulty=" + difficulty + " music=" + music +
                " max=" + difficulty.maxEnemies + " spawn=" + difficulty.spawnCycle);
    }
    @Override protected void onResume() { super.onResume(); audio.resume(); game.resume(); }
    @Override protected void onPause() { game.pause(); audio.pause(); super.onPause(); }
    @Override protected void onDestroy() { game.pause(); audio.release(); super.onDestroy(); }
}
