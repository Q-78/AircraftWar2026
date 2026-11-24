package edu.hitsz.aircraftwar;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** Android-independent model. All mutation belongs to the single game thread. */
public final class GameWorld {
    public static final int WIDTH = 512, HEIGHT = 768;
    private static final float STEP = .04f;
    public static final int HERO = 0, MOB = 1, ELITE = 2, ELITE_PLUS = 3,
            HERO_BULLET = 4, ENEMY_BULLET = 5, ELITE_PRO = 6, BOSS = 7,
            BLOOD = 8, BOMB = 9, FIRE = 10, FIRE_PLUS = 11, FREEZE = 12;
    public enum Event { HIT, SUPPLY, BOMB, BOSS_ENTER, BOSS_EXIT, GAME_OVER }
    public interface Events { void onEvent(Event event); }

    public static final class Object {
        public float x, y, vx, vy;
        public final int kind;
        public final float w, h;
        public int hp, power;
        float effectUntil, movementFactor = 1;
        Object(int kind, float x, float y, float vx, float vy,
               float w, float h, int hp, int power) {
            this.kind = kind; this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.w = w; this.h = h; this.hp = hp; this.power = power;
        }
        boolean aircraft() { return kind <= ELITE_PLUS || kind == ELITE_PRO || kind == BOSS; }
        boolean hits(Object other) {
            return Math.abs(x - other.x) < (w + other.w) / 2f
                    && Math.abs(y - other.y) < (h / (aircraft() ? 2f : 1f)
                    + other.h / (other.aircraft() ? 2f : 1f)) / 2f;
        }
        void forward(float elapsed) {
            if (elapsed >= effectUntil) movementFactor = 1;
            x += vx * movementFactor; y += vy * movementFactor;
            if (aircraft() && (x <= 0 || x >= WIDTH)) vx = -vx;
        }
    }
    public final Difficulty difficulty;
    public final Object hero = new Object(HERO, WIDTH / 2f, HEIGHT - 83, 0, 0, 100, 83, 100, 30);
    public final List<Object> enemies = new ArrayList<>(), heroBullets = new ArrayList<>(),
            enemyBullets = new ArrayList<>(), props = new ArrayList<>();
    public int score, level, bossWarning;
    public boolean over;
    public float background;
    private int spawnCounter, heroShootCounter, enemyShootCounter, comboCount, ticks, bossCount;
    private int nextBossScore, fireKind;
    private float accumulator, lastKillAt, elapsed, fireUntil;
    private boolean bossPresent, bossActive;
    private final Random random;
    private final Events events;

    public GameWorld(Difficulty difficulty, Events events) { this(difficulty, events, new Random()); }
    GameWorld(Difficulty difficulty, Events events, Random random) {
        this.difficulty = difficulty; this.events = events; this.random = random;
        nextBossScore = difficulty.bossScore;
    }
    public double spawnCycle() { return Math.max(difficulty == Difficulty.HARD ? 8 : 12,
            difficulty.spawnCycle - level * (difficulty == Difficulty.HARD ? 2 : 1.5)); }
    public double heroCycle() { return Math.max(10, difficulty.heroCycle - (difficulty == Difficulty.HARD ? level : 0)); }
    public double enemyCycle() { return Math.max(8, difficulty.enemyCycle - (difficulty == Difficulty.HARD ? level * 1.5 : 0)); }
    public int speedEnhance() { return Math.min(difficulty == Difficulty.HARD ? 10 : 6, level); }
    public int hpEnhance() { return level * (difficulty == Difficulty.HARD ? 8 : 5); }
    public void moveHero(float x, float y) {
        hero.x = Math.max(hero.w / 2, Math.min(WIDTH - hero.w / 2, x));
        hero.y = Math.max(hero.h / 2, Math.min(HEIGHT - hero.h / 2, y));
    }
    public void update(float dt) {
        if (over) return;
        accumulator += Math.max(0, Math.min(dt, .2f));
        while (accumulator >= STEP && !over) { tick(); accumulator -= STEP; }
    }
    private void tick() {
        elapsed += STEP; ticks++;
        if (difficulty.stepCycle > 0) level = ticks / difficulty.stepCycle;
        if (bossWarning > 0) bossWarning--;
        if (elapsed >= fireUntil) fireKind = 0;
        background = (background + 1) % HEIGHT;
        if (++spawnCounter >= spawnCycle()) { spawnCounter = 0; spawn(); }
        if (++heroShootCounter >= heroCycle()) {
            heroShootCounter = 0;
            shoot(hero, fireKind == FIRE_PLUS ? 12 : fireKind == FIRE ? 3 : 1,
                    fireKind == FIRE_PLUS, fireKind == FIRE ? 6 : 0, 10, heroBullets);
        }
        if (++enemyShootCounter >= enemyCycle()) {
            enemyShootCounter = 0;
            for (Object e : enemies) {
                if (e.kind != MOB) shoot(e, e.kind == BOSS ? 20 : e.kind == ELITE_PLUS ? 2 : 3,
                        e.kind == BOSS, e.kind == ELITE_PRO ? 2 : 0,
                        e.kind == ELITE_PLUS ? 15 : 10, enemyBullets);
            }
        }
        for (Object e : enemies) e.forward(elapsed);
        for (Object b : heroBullets) b.forward(elapsed);
        for (Object b : enemyBullets) b.forward(elapsed);
        for (Object p : props) p.forward(elapsed);
        resolveHits();
    }
    private void shoot(Object a, int count, boolean circle, int spread, int spacing, List<Object> target) {
        boolean friendly = a.kind == HERO;
        for (int i = 0; i < count; i++) {
            float vx = circle ? Math.round(7 * Math.cos(2 * Math.PI * i / count))
                    : spread == 0 ? 0 : -spread + i * 2 * spread / (count - 1);
            float vy = circle ? Math.round(7 * Math.sin(2 * Math.PI * i / count))
                    : a.vy * a.movementFactor + (friendly ? -5 : 5);
            float x = a.x + (circle ? 0 : (2 * i - count + 1) * (spread > 0 ? 8 : spacing));
            target.add(new Object(friendly ? HERO_BULLET : ENEMY_BULLET, x,
                    a.y + (friendly ? -2 : 2), vx, vy, 10, friendly ? 25 : 18, 1, a.power));
        }
    }
    private void spawn() {
        if (difficulty.bossScore > 0 && score >= nextBossScore && !hasBoss()) {
            if (!bossPresent) { bossPresent = true; bossWarning = 75; return; }
            if (bossWarning > 0) return;
            enemies.add(new Object(BOSS, WIDTH / 2f, HEIGHT / 10f, 1 + speedEnhance(), 0,
                    300, 200, difficulty.bossHp + (difficulty == Difficulty.HARD ? bossCount * 60 : 0), 25));
            bossActive = true; bossCount++; nextBossScore += difficulty.bossScore;
            events.onEvent(Event.BOSS_ENTER); return;
        }
        if (enemies.size() >= difficulty.maxEnemies) return;
        int x = random.nextInt(WIDTH - 75), y = random.nextInt((int) (HEIGHT * .05f) + 1);
        double roll = random.nextDouble();
        int kind = roll < difficulty.mobLine ? MOB : roll < difficulty.eliteLine ? ELITE
                : roll < difficulty.plusLine ? ELITE_PLUS : ELITE_PRO;
        enemies.add(new Object(kind, x, y, kind == ELITE_PLUS || kind == ELITE_PRO ? 2 : 0,
                (kind == MOB ? 10 : kind == ELITE_PRO ? 14 : 12) + speedEnhance(),
                kind == MOB ? 75 : kind == ELITE_PRO ? 100 : 105, kind == MOB ? 50 : kind == ELITE_PRO ? 83 : 68,
                (kind == ELITE_PLUS ? 40 : kind == ELITE_PRO ? 50 : 30) + hpEnhance(),
                kind == ELITE_PRO ? 25 : 20));
    }
    public boolean hasBoss() {
        for (Object e : enemies) if (e.kind == BOSS && e.hp > 0) return true;
        return false;
    }
    private boolean outside(Object b) { return b.x <= 0 || b.x >= WIDTH || b.y <= 0 || b.y >= HEIGHT; }
    private void resolveHits() {
        Iterator<Object> eb = enemyBullets.iterator();
        while (eb.hasNext()) {
            Object b = eb.next();
            if (outside(b)) { eb.remove(); continue; }
            if (hero.hits(b)) { hero.hp -= b.power; eb.remove(); events.onEvent(Event.HIT); }
        }
        Iterator<Object> hb = heroBullets.iterator();
        while (hb.hasNext()) {
            Object b = hb.next();
            if (outside(b)) { hb.remove(); continue; }
            for (Object e : enemies) if (e.hp > 0 && e.hits(b)) {
                e.hp -= b.power; hb.remove(); events.onEvent(Event.HIT);
                if (e.hp <= 0) { addScore(e.kind == BOSS ? 50 : 10); dropProps(e); }
                break;
            }
        }
        for (Object e : enemies) if (e.hp > 0 && e.hits(hero)) { e.hp = 0; hero.hp = 0; }
        // Death wins over a supply encountered in the same tick.
        if (hero.hp > 0) {
            Iterator<Object> ps = props.iterator();
            while (ps.hasNext()) {
                Object p = ps.next();
                if (p.y >= HEIGHT) { ps.remove(); continue; }
                if (hero.hits(p)) { ps.remove(); activate(p.kind); }
            }
        }
        enemies.removeIf(e -> e.hp <= 0 || e.y >= HEIGHT);
        if (bossActive && !hasBoss()) {
            bossActive = false; bossPresent = false; events.onEvent(Event.BOSS_EXIT);
        }
        if (hero.hp <= 0) { hero.hp = 0; over = true; events.onEvent(Event.GAME_OVER); }
    }
    private void dropProps(Object e) {
        if (e.kind == MOB || (e.kind != BOSS && random.nextDouble() >= .5)) return;
        int count = e.kind == BOSS ? 3 : 1;
        for (int i = 0; i < count; i++) {
            double roll = random.nextDouble();
            int kind;
            if (e.kind == ELITE) kind = roll < .33 ? BLOOD : roll < .66 ? FIRE : FIRE_PLUS;
            else if (e.kind == ELITE_PLUS) kind = new int[]{BLOOD, BOMB, FIRE, FIRE_PLUS}[(int)(roll * 4)];
            else kind = BLOOD + (int)(roll * 5);
            int[] widths = {33, 34, 35, 34, 35}, heights = {30, 34, 33, 34, 35};
            props.add(new Object(kind, e.x, e.y, 0, 5, widths[kind - BLOOD], heights[kind - BLOOD], 1, 0));
        }
    }
    private void activate(int kind) {
        if (kind == BOMB) {
            events.onEvent(Event.BOMB); enemyBullets.clear();
            for (Object e : enemies) if (e.hp > 0 && e.kind != BOSS) {
                e.hp = e.kind == ELITE_PRO ? e.hp - 50 : 0;
                if (e.hp <= 0) addScore(10);
            }
        } else {
            events.onEvent(Event.SUPPLY);
            if (kind == BLOOD) hero.hp = Math.min(100, hero.hp + 30);
            if (kind == FIRE || kind == FIRE_PLUS) {
                fireKind = kind; fireUntil = elapsed + (kind == FIRE ? 5 : 8);
            }
            if (kind == FREEZE) {
                for (Object e : enemies) if (e.kind != BOSS) {
                    e.movementFactor = e.kind == ELITE_PRO ? .5f : 0;
                    e.effectUntil = e.kind == MOB ? Float.POSITIVE_INFINITY : elapsed +
                            (e.kind == ELITE ? 4 : e.kind == ELITE_PLUS ? 3 : 5);
                }
                for (Object b : enemyBullets) { b.movementFactor = 0; b.effectUntil = elapsed + 5; }
            }
        }
    }
    private void addScore(int base) {
        if (elapsed - lastKillAt > 3) comboCount = 0;
        comboCount++; lastKillAt = elapsed;
        score += Math.round(base * (1f + Math.min(comboCount - 1, 20) * .05f));
    }
}
