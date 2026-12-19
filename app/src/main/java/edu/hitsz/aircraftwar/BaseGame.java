package edu.hitsz.aircraftwar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

public final class BaseGame extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    public interface SnapshotListener { void update(int score, boolean over, float x, float y, int hp); }
    public volatile SnapshotListener snapshotListener;
    private final SurfaceHolder holder;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final GameWorld world;
    private final Bitmap bg, hero, mob, elite, elitePlus, elitePro, boss, heroBullet, enemyBullet;
    private final Bitmap[] props = new Bitmap[5];
    private volatile boolean surfaceReady, activityReady = false, running;
    private volatile float[] desiredPosition;
    private volatile Thread thread;
    private volatile boolean simulationEnabled = true, multiplayer;
    private volatile int player;
    private volatile float[] opponent;

    public void waitForOpponent() { multiplayer = true; simulationEnabled = false; }
    public void startBattle(int index) {
        player = index;
        desiredPosition = new float[]{index == 0 ? 156 : 356, GameWorld.HEIGHT - 110};
        opponent = new float[]{index == 0 ? 356 : 156, GameWorld.HEIGHT - 110, 100};
        simulationEnabled = true;
    }
    public void updateOpponent(float x, float y, int hp) { opponent = new float[]{x, y, hp}; }

    public BaseGame(Context context, Difficulty difficulty, GameWorld.Events events) {
        super(context);
        world = new GameWorld(difficulty, events);
        holder = getHolder(); holder.addCallback(this);
        bg = BitmapFactory.decodeResource(getResources(), difficulty == Difficulty.EASY ? R.drawable.bg :
                difficulty == Difficulty.NORMAL ? R.drawable.bg2 : R.drawable.bg3);
        hero = BitmapFactory.decodeResource(getResources(), R.drawable.hero);
        mob = BitmapFactory.decodeResource(getResources(), R.drawable.mob);
        elite = BitmapFactory.decodeResource(getResources(), R.drawable.elite);
        elitePlus = BitmapFactory.decodeResource(getResources(), R.drawable.eliteplus);
        heroBullet = BitmapFactory.decodeResource(getResources(), R.drawable.bullet_hero);
        enemyBullet = BitmapFactory.decodeResource(getResources(), R.drawable.bullet_enemy);
        elitePro = BitmapFactory.decodeResource(getResources(), R.drawable.elitepro);
        boss = BitmapFactory.decodeResource(getResources(), R.drawable.boss);
        int[] resources = {R.drawable.prop_blood, R.drawable.prop_bomb, R.drawable.prop_bullet,
                R.drawable.prop_bulletplus, R.drawable.prop_freeze};
        for (int i = 0; i < resources.length; i++) props[i] = BitmapFactory.decodeResource(getResources(), resources[i]);
        setFocusable(true);
    }

    @Override public void surfaceCreated(SurfaceHolder h) {
        surfaceReady = true;
        // A connection can fail before onResume; a paused surface still needs its first picture.
        if (!activityReady) renderFrame();
        start();
    }
    @Override public void surfaceChanged(SurfaceHolder h, int format, int width, int height) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { surfaceReady = false; stop(); }
    public void pause() { activityReady = false; stop(); }
    public void resume() { activityReady = true; start(); }
    private synchronized void start() {
        if (!surfaceReady || !activityReady || (thread != null && thread.isAlive())) return;
        running = true; thread = new Thread(this, "GameLoop"); thread.start();
    }
    private void stop() {
        Thread old;
        synchronized (this) { running = false; old = thread; }
        if (old != null && old != Thread.currentThread()) {
            old.interrupt();
            try { old.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    @Override public void run() {
        long previous = System.nanoTime();
        while (running && thread == Thread.currentThread()) {
            long now = System.nanoTime();
            float dt = (now - previous) / 1_000_000_000f; previous = now;
            float[] desired = desiredPosition;
            if (simulationEnabled && desired != null && !world.over) world.moveHero(desired[0], desired[1]);
            if (simulationEnabled) world.update(dt);
            SnapshotListener listener = snapshotListener;
            if(simulationEnabled && listener != null) listener.update(world.score, world.over,
                    world.hero.x, world.hero.y, Math.max(0, world.hero.hp));
            renderFrame();
            // Two software-rendered emulators share the host CPU. Keep model ticks unchanged,
            // but avoid drawing the static lobby at 60 FPS or both online canvases unnecessarily.
            long frameNanos = !simulationEnabled ? 66_666_667 : multiplayer ? 33_333_333 : 16_666_667;
            long sleep = (frameNanos - (System.nanoTime() - now)) / 1_000_000;
            if (sleep > 0) try { Thread.sleep(sleep); } catch (InterruptedException e) { break; }
        }
    }

    private void renderFrame() {
        Canvas canvas = null;
        try { canvas = holder.lockCanvas(); if (canvas != null) drawWorld(canvas); }
        catch (IllegalArgumentException ignored) { }
        finally { if (canvas != null) holder.unlockCanvasAndPost(canvas); }
    }

    private void drawWorld(Canvas c) {
        float scale = Math.min(c.getWidth() / (float) GameWorld.WIDTH,
                c.getHeight() / (float) GameWorld.HEIGHT);
        float left = (c.getWidth() - GameWorld.WIDTH * scale) / 2f;
        float top = (c.getHeight() - GameWorld.HEIGHT * scale) / 2f;
        c.drawColor(Color.BLACK); c.save(); c.translate(left, top); c.scale(scale, scale);
        c.clipRect(0, 0, GameWorld.WIDTH, GameWorld.HEIGHT);
        paint.setColor(Color.WHITE);
        float shift = world.background;
        c.drawBitmap(bg, null, new RectF(0, shift - GameWorld.HEIGHT, GameWorld.WIDTH, shift), paint);
        c.drawBitmap(bg, null, new RectF(0, shift, GameWorld.WIDTH, shift + GameWorld.HEIGHT), paint);
        for (GameWorld.Object e : world.enemies) drawBitmap(c, bitmapFor(e.kind), e);
        for (GameWorld.Object p : world.props) drawBitmap(c, props[p.kind - GameWorld.BLOOD], p);
        for (GameWorld.Object b : world.heroBullets) drawBitmap(c, heroBullet, b);
        for (GameWorld.Object b : world.enemyBullets) drawBitmap(c, enemyBullet, b);
        drawBitmap(c, hero, world.hero);
        if (multiplayer) {
            float[] remote = opponent;
            if (remote != null) {
                paint.setAlpha(remote[2] > 0 ? 190 : 65);
                c.drawBitmap(hero, null, new RectF(remote[0] - 50, remote[1] - 41.5f,
                        remote[0] + 50, remote[1] + 41.5f), paint);
                paint.setAlpha(255); paint.setColor(Color.CYAN); paint.setTextSize(18);
                c.drawText("P" + (2 - player) + " 对方 HP " + (int)remote[2],
                        Math.max(4, Math.min(330, remote[0] - 50)), remote[1] - 48, paint);
            }
            paint.setColor(Color.YELLOW); paint.setTextSize(18);
            c.drawText("P" + (player + 1) + " 我", world.hero.x - 36, world.hero.y + 55, paint);
            paint.setColor(Color.WHITE);
        }
        paint.setTextSize(24); c.drawText("SCORE " + world.score, 12, 32, paint);
        c.drawText("HP " + world.hero.hp, 385, 32, paint);
        paint.setTextSize(18); c.drawText(world.difficulty.label + "  Lv." + world.level, 12, 58, paint);
        for (GameWorld.Object e : world.enemies) if (e.kind == GameWorld.BOSS)
            c.drawText("BOSS HP " + e.hp, 180, 58, paint);
        if (world.bossWarning > 0) { paint.setTextSize(30); c.drawText("BOSS 即将登场", 140, 320, paint); }
        if (world.over) { paint.setTextSize(42); c.drawText("GAME OVER", 125, 370, paint); }
        c.restore();
    }
    private Bitmap bitmapFor(int kind) {
        if (kind == GameWorld.BOSS) return boss;
        if (kind == GameWorld.ELITE_PRO) return elitePro;
        if (kind == GameWorld.ELITE) return elite;
        if (kind == GameWorld.ELITE_PLUS) return elitePlus;
        return mob;
    }
    private void drawBitmap(Canvas c, Bitmap image, GameWorld.Object o) {
        paint.setColor(Color.WHITE);
        c.drawBitmap(image, null, new RectF(o.x - o.w / 2, o.y - o.h / 2,
                o.x + o.w / 2, o.y + o.h / 2), paint);
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            float scale = Math.min(getWidth() / (float) GameWorld.WIDTH,
                    getHeight() / (float) GameWorld.HEIGHT);
            if (scale <= 0) return true;
            float x = (event.getX() - (getWidth() - GameWorld.WIDTH * scale) / 2f) / scale;
            float y = (event.getY() - (getHeight() - GameWorld.HEIGHT * scale) / 2f) / scale;
            desiredPosition = new float[]{x, y};
            return true;
        }
        return action == MotionEvent.ACTION_UP || super.onTouchEvent(event);
    }
}
