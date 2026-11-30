package edu.hitsz.aircraftwar.rank;
import java.util.Comparator;
import edu.hitsz.aircraftwar.Difficulty;

public final class ScoreRecord {
    public final String id, name;
    public final int score;
    public final long time;
    public final Difficulty difficulty;
    public static final Comparator<ScoreRecord> ORDER = Comparator.comparingInt((ScoreRecord r) -> r.score)
            .reversed().thenComparingLong(r -> r.time).thenComparing(r -> r.id);
    public ScoreRecord(String id, String name, int score, long time, Difficulty difficulty) {
        if (id == null || id.isEmpty() || name == null || name.trim().isEmpty()
                || name.trim().length() > 20 || score < 0 || time < 0 || difficulty == null)
            throw new IllegalArgumentException("姓名须为 1–20 个字符，分数须为非负整数");
        this.id=id; this.name=name.trim(); this.score=score; this.time=time; this.difficulty=difficulty;
    }
}
