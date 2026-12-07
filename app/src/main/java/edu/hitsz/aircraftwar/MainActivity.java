package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Switch;

public final class MainActivity extends Activity {
    private boolean musicEnabled;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_main);
        getWindow().getInsetsController().setSystemBarsAppearance(0,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        Switch music = findViewById(R.id.music_switch);
        musicEnabled = getPreferences(MODE_PRIVATE).getBoolean("music", true);
        music.setChecked(musicEnabled);
        music.setOnCheckedChangeListener((button, checked) -> {
            musicEnabled = checked; getPreferences(MODE_PRIVATE).edit().putBoolean("music", checked).apply();
        });
        findViewById(R.id.open_network).setOnClickListener(v -> startActivity(new Intent(this, NetworkActivity.class).putExtra("music_enabled",musicEnabled)));
        findViewById(R.id.open_rank).setOnClickListener(v -> startActivity(new Intent(this, RankActivity.class)));
        findViewById(R.id.easy).setOnClickListener(v -> start(Difficulty.EASY));
        findViewById(R.id.normal).setOnClickListener(v -> start(Difficulty.NORMAL));
        findViewById(R.id.hard).setOnClickListener(v -> start(Difficulty.HARD));
    }
    private void start(Difficulty difficulty) {
        Intent intent = new Intent(this, GameActivity.class);
        intent.putExtra(GameActivity.EXTRA_DIFFICULTY, difficulty.name());
        intent.putExtra(GameActivity.EXTRA_MUSIC, musicEnabled);
        startActivity(intent);
    }
}
