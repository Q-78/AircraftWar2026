package edu.hitsz.aircraftwar;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class GameWorldTest {
    private static int checks;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name); checks++;
    }
    private static GameWorld make(Difficulty d, List<GameWorld.Event> events) {
        return new GameWorld(d, events::add, new Random(7));
    }
    private static void safeTicks(GameWorld w, int count) {
        for (int i = 0; i < count; i++) {
            w.enemies.clear(); w.enemyBullets.clear(); w.heroBullets.clear(); w.update(.04f);
        }
    }
    private static void prop(GameWorld w, int type) {
        w.props.add(new GameWorld.Object(type, w.hero.x, w.hero.y, 0, 0, 40, 40, 1, 0)); w.update(.04f);
    }
    public static void main(String[] args) {
        check(Difficulty.parse(null) == Difficulty.EASY && Difficulty.parse("BAD") == Difficulty.EASY, "invalid intent fallback");
        for (Difficulty d : Difficulty.values()) {
            List<GameWorld.Event> events = new ArrayList<>(); GameWorld w = make(d, events);
            for (int i = 0; i < d.spawnCycle - 1; i++) w.update(.04f);
            check(w.enemies.isEmpty(), d + " no early spawn"); w.update(.04f);
            check(w.enemies.size() == 1, d + " initial spawn");
            safeTicks(w, (d.stepCycle == 0 ? 500 : d.stepCycle) - d.spawnCycle);
            check(w.level == (d == Difficulty.EASY ? 0 : 1), d + " progression");
            check(w.hpEnhance() == (d == Difficulty.EASY ? 0 : d == Difficulty.NORMAL ? 5 : 8), d + " hp progression");
            check(w.spawnCycle() == (d == Difficulty.EASY ? 28 : d == Difficulty.NORMAL ? 20.5 : 16), d + " spawn progression");
        }
        List<GameWorld.Event> ev = new ArrayList<>(); GameWorld w = make(Difficulty.EASY, ev);
        w.score = 1000; safeTicks(w, 200);
        check(!w.hasBoss() && w.bossWarning == 0, "easy has no boss");
        for (Difficulty d : new Difficulty[]{Difficulty.NORMAL, Difficulty.HARD}) {
            ev = new ArrayList<>(); w = make(d, ev); w.score = d.bossScore;
            for (int i = 0; i < 120; i++) { w.enemyBullets.clear(); w.update(.04f); }
            check(w.hasBoss(), d + " score triggers boss after warning");
            GameWorld.Object boss = w.enemies.stream().filter(e -> e.kind == GameWorld.BOSS).findFirst().get();
            check(boss.hp == d.bossHp, d + " initial boss hp");
            boss.x = 256; boss.vx = 0; boss.hp = 30;
            w.heroBullets.add(new GameWorld.Object(GameWorld.HERO_BULLET, boss.x, boss.y, 0, 0, 10, 25, 1, 30)); w.update(.04f);
            check(!w.hasBoss() && ev.contains(GameWorld.Event.BOSS_EXIT), d + " boss death restores bgm event");
            check(w.props.size() == 3, "boss drops three supplies");
            w.score = d.bossScore * 2;
            for (int i = 0; i < 140; i++) { w.heroBullets.clear(); w.enemyBullets.clear(); w.enemies.removeIf(e -> e.kind != GameWorld.BOSS); w.update(.04f); }
            boss = w.enemies.stream().filter(e -> e.kind == GameWorld.BOSS).findFirst().get();
            check(boss.hp == d.bossHp + (d == Difficulty.HARD ? 60 : 0), d + " repeat boss hp");
            check(ev.stream().filter(e -> e == GameWorld.Event.BOSS_ENTER).count() == 2, "exactly two boss entrances");
        }
        ev = new ArrayList<>(); w = make(Difficulty.EASY, ev);
        w.hero.hp = 40; prop(w, GameWorld.BLOOD); check(w.hero.hp == 70, "blood +30");
        prop(w, GameWorld.BLOOD); prop(w, GameWorld.BLOOD); check(w.hero.hp == 100, "blood max100");
        prop(w, GameWorld.FIRE); w.heroBullets.clear();
        for (int i=0;i<18;i++) w.update(.04f);
        check(w.heroBullets.size() == 3, "scatter fire");
        safeTicks(w, 130); w.heroBullets.clear();
        for (int i=0;i<18;i++) { w.enemies.clear(); w.update(.04f); }
        check(w.heroBullets.size() == 1, "fire expires in simulation time");
        w.enemies.clear(); w.enemyBullets.clear();
        GameWorld.Object boss = new GameWorld.Object(GameWorld.BOSS, 100, 100, 1, 0, 150, 100, 200, 25);
        GameWorld.Object pro = new GameWorld.Object(GameWorld.ELITE_PRO, 300, 100, 2, 14, 105, 68, 70, 25);
        w.enemies.add(boss); w.enemies.add(pro);
        w.enemyBullets.add(new GameWorld.Object(GameWorld.ENEMY_BULLET, 200, 200, 0, 5, 10, 18, 1, 20));
        prop(w, GameWorld.BOMB);
        check(boss.hp == 200 && pro.hp == 20 && w.enemyBullets.isEmpty(), "bomb immunity damage and bullet clear");
        w.enemyBullets.add(new GameWorld.Object(GameWorld.ENEMY_BULLET, 100, 200, 0, 5, 10, 18, 1, 20));
        prop(w, GameWorld.FREEZE);
        GameWorld.Object frozen = w.enemyBullets.get(0);
        float frozenY = frozen.y;
        check(boss.movementFactor == 1 && pro.movementFactor == .5, "freeze boss immunity and pro slow");
        for (int i=0;i<130;i++) { w.enemies.clear(); w.heroBullets.clear(); w.update(.04f); }
        check(frozen.movementFactor == 1 && frozen.y > frozenY, "frozen bullet resumes after five seconds");
        w.enemies.clear(); w.heroBullets.clear(); w.enemyBullets.clear();
        w.enemyBullets.add(new GameWorld.Object(GameWorld.ENEMY_BULLET, w.hero.x, w.hero.y, 0, 0, 10, 18, 1, 100));
        w.update(.04f); int eventCount = ev.size(); w.update(1);
        check(w.over && w.hero.hp == 0 && ev.contains(GameWorld.Event.HIT), "enemy bullet hit and death");
        check(ev.size() == eventCount && ev.stream().filter(e -> e == GameWorld.Event.GAME_OVER).count() == 1, "gameover once");
        System.out.println("PASS " + checks + " model assertions");
    }
}
