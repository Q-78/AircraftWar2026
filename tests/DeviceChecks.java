package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Switch;
import java.lang.reflect.Field;

/** Separate instrumentation APK. Fixtures never ship in the game APK. */
public final class DeviceChecks extends Instrumentation {
    private int checks;
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    private void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        checks++; Log.i("AWTest", "PASS " + name);
    }
    private BaseGame game(GameActivity a) throws Exception {
        Field f = GameActivity.class.getDeclaredField("game"); f.setAccessible(true); return (BaseGame) f.get(a);
    }
    private void fixture(BaseGame game, Runnable action) {
        runOnMainSync(() -> { game.pause(); action.run(); game.resume(); });
        SystemClock.sleep(200);
    }
    private void screenshot(String name) throws Exception {
        android.graphics.Bitmap bitmap = getUiAutomation().takeScreenshot();
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(getTargetContext().getExternalFilesDir(null), name + ".png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
        bitmap.recycle();
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            for (Difficulty difficulty : Difficulty.values()) {
                MainActivity menu = (MainActivity) startActivitySync(new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                ActivityMonitor monitor = addMonitor(GameActivity.class.getName(), null, false);
                int id = difficulty == Difficulty.EASY ? R.id.easy : difficulty == Difficulty.NORMAL ? R.id.normal : R.id.hard;
                runOnMainSync(() -> { ((Switch) menu.findViewById(R.id.music_switch)).setChecked(true); menu.findViewById(id).performClick(); });
                GameActivity a = (GameActivity) waitForMonitorWithTimeout(monitor, 5000); removeMonitor(monitor);
                check(a != null, difficulty + " XML button navigation");
                BaseGame g = game(a); SystemClock.sleep(1300);
                screenshot(difficulty.name().toLowerCase());
                check(g.world.difficulty == difficulty, difficulty + " Intent read");
                check(a.getIntent().getBooleanExtra(GameActivity.EXTRA_MUSIC, false), "music extra on");
                runOnMainSync(g::pause);
                check(g.world.enemies.size() > 0, difficulty + " world advances");
                if (difficulty != Difficulty.EASY) {
                    fixture(g, () -> { g.world.enemies.clear(); g.world.enemyBullets.clear(); g.world.heroBullets.clear();
                        g.world.score = difficulty.bossScore;
                        for (int i=0;i<120;i++) { g.world.enemies.removeIf(e -> e.kind != GameWorld.BOSS); g.world.enemyBullets.clear(); g.world.heroBullets.clear(); g.world.update(.04f); }
                    });
                    check(g.world.hasBoss(), difficulty + " real boss rule");
                    screenshot(difficulty.name().toLowerCase() + "-boss-fixture");
                    SystemClock.sleep(500);
                    fixture(g, () -> {
                        g.world.enemies.removeIf(e -> e.kind != GameWorld.BOSS); g.world.enemyBullets.clear();
                        GameWorld.Object boss = g.world.enemies.get(0); boss.hp = 30; boss.vx = 0;
                        g.world.heroBullets.add(new GameWorld.Object(GameWorld.HERO_BULLET, boss.x, boss.y, 0, 0, 10, 25, 1, 30));
                        g.world.update(.04f);
                    });
                    check(!g.world.hasBoss(), difficulty + " boss killed by hero bullet");
                }
                fixture(g, () -> {
                    g.world.enemies.clear(); g.world.enemyBullets.clear(); g.world.props.clear(); g.world.hero.hp = 50;
                    g.world.props.add(new GameWorld.Object(GameWorld.BLOOD, g.world.hero.x, g.world.hero.y, 0, 0, 40, 40, 1, 0));
                    g.world.update(.04f);
                });
                check(g.world.hero.hp == 80, "supply collision +30");
                fixture(g, () -> {
                    g.world.props.add(new GameWorld.Object(GameWorld.BOMB, g.world.hero.x, g.world.hero.y, 0, 0, 40, 40, 1, 0));
                    g.world.update(.04f);
                });
                // Exercise the actual Activity lifecycle via HOME and launcher return.
                getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
                SystemClock.sleep(700);
                float background = g.world.background;
                SystemClock.sleep(300); check(g.world.background == background, "HOME pauses game loop");
                getUiAutomation().executeShellCommand("am task focus " + a.getTaskId()).close();
                SystemClock.sleep(700);
                check(a.hasWindowFocus(), "task foreground resumes same game");
                fixture(g, () -> {
                    g.world.enemies.clear(); g.world.enemyBullets.clear();
                    g.world.enemyBullets.add(new GameWorld.Object(GameWorld.ENEMY_BULLET, g.world.hero.x, g.world.hero.y, 0, 0, 10, 18, 1, 100));
                    g.world.update(.04f);
                });
                check(g.world.over, "enemy bullet ends game");
                screenshot(difficulty.name().toLowerCase() + "-gameover-fixture");
                SystemClock.sleep(500);
                runOnMainSync(() -> a.findViewById(R.id.back_menu).performClick());
                SystemClock.sleep(500); runOnMainSync(menu::finish);
            }
            MainActivity menu = (MainActivity) startActivitySync(new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            ActivityMonitor monitor = addMonitor(GameActivity.class.getName(), null, false);
            runOnMainSync(() -> { ((Switch) menu.findViewById(R.id.music_switch)).setChecked(false); menu.findViewById(R.id.easy).performClick(); });
            GameActivity a = (GameActivity) waitForMonitorWithTimeout(monitor, 5000); removeMonitor(monitor);
            check(!a.getIntent().getBooleanExtra(GameActivity.EXTRA_MUSIC, true), "switch off extra");
            BaseGame g = game(a); SystemClock.sleep(800);
            fixture(g, () -> { g.world.hero.hp=0; g.world.update(.04f); });
            SystemClock.sleep(300); runOnMainSync(a::finish); SystemClock.sleep(300);
            check(!((Switch) menu.findViewById(R.id.music_switch)).isChecked(), "switch retained on return");
            SystemClock.sleep(1300);
            runOnMainSync(() -> ((Switch) menu.findViewById(R.id.music_switch)).setChecked(true));
            for (int i = 0; i < 4; i++) {
                ActivityMonitor quick = addMonitor(GameActivity.class.getName(), null, false);
                runOnMainSync(() -> menu.findViewById(R.id.easy).performClick());
                GameActivity fast = (GameActivity) waitForMonitorWithTimeout(quick, 5000); removeMonitor(quick);
                BaseGame fastGame = game(fast);
                for (int j = 0; j < 4; j++) runOnMainSync(() -> { fastGame.pause(); fastGame.resume(); });
                long loops = Thread.getAllStackTraces().keySet().stream().filter(t -> t.isAlive() && t.getName().equals("GameLoop")).count();
                check(loops <= 1, "at most one game loop after rapid resume");
                runOnMainSync(fast::finish); SystemClock.sleep(1200);
            }
            runOnMainSync(menu::finish);
            result.putString("stream", "PASS " + checks + " device assertions; controlled gameplay fixtures\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable t) {
            Log.e("AWTest", "FAILED", t); result.putString("stream", "FAIL " + t + "\n"); finish(Activity.RESULT_CANCELED, result);
        }
    }
}
