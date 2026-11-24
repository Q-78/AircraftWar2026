package edu.hitsz.aircraftwar;

/** Parameters copied from desktop EasyGame / NormalGame / HardGame. */
public enum Difficulty {
    EASY("简单", 4, 28, 18, 28, 0, 0, 0, .70, .90, 1),
    NORMAL("普通", 5, 22, 20, 22, 120, 200, 500, .45, .75, .92),
    HARD("困难", 7, 18, 20, 18, 100, 240, 400, .30, .60, .85);

    public final String label;
    public final int maxEnemies, spawnCycle, heroCycle, enemyCycle, bossScore, bossHp, stepCycle;
    public final double mobLine, eliteLine, plusLine;
    Difficulty(String label, int max, int spawn, int hero, int enemy, int score, int hp,
               int step, double mob, double elite, double plus) {
        this.label = label; maxEnemies = max; spawnCycle = spawn; heroCycle = hero;
        enemyCycle = enemy; bossScore = score; bossHp = hp; stepCycle = step;
        mobLine = mob; eliteLine = elite; plusLine = plus;
    }
    public static Difficulty parse(String value) {
        for (Difficulty d : values()) if (d.name().equals(value)) return d;
        return EASY;
    }
}
