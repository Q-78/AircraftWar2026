package edu.hitsz.aircraftwar;

import edu.hitsz.aircraftwar.rank.ScoreRecord;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Runs on the Mac JVM; does not access Android, a database, or an emulator. */
public final class ScoreRecordTest {
    private static int checks;
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }
    private static void rejects(Runnable input, String label) {
        try { input.run(); } catch (IllegalArgumentException expected) { checks++; return; }
        throw new AssertionError(label);
    }
    private static ScoreRecord record(String id, int score, long time) {
        return new ScoreRecord(id, "玩家", score, time, Difficulty.EASY);
    }
    public static void main(String[] args) {
        ScoreRecord name = new ScoreRecord("name", "  中文, O'Neil  ", 0, 0, Difficulty.HARD);
        check(name.name.equals("中文, O'Neil"), "trim surrounding whitespace, preserve punctuation");
        check(name.score == 0 && name.time == 0 && name.difficulty == Difficulty.HARD, "zero score and difficulty");
        check(new ScoreRecord("max", "中".repeat(20), Integer.MAX_VALUE, Long.MAX_VALUE,
                Difficulty.NORMAL).name.length() == 20, "upper boundaries");
        rejects(() -> new ScoreRecord("id", " \t", 1, 1, Difficulty.EASY), "blank name");
        rejects(() -> new ScoreRecord("id", null, 1, 1, Difficulty.EASY), "null name");
        rejects(() -> new ScoreRecord("id", "中".repeat(21), 1, 1, Difficulty.EASY), "long name");
        rejects(() -> record("id", -1, 1), "negative score");
        rejects(() -> record("id", 1, -1), "negative time");
        rejects(() -> record("", 1, 1), "empty identity");
        rejects(() -> record(null, 1, 1), "null identity");
        rejects(() -> new ScoreRecord("id", "玩家", 1, 1, null), "null difficulty");
        List<ScoreRecord> rows = new ArrayList<>(Arrays.asList(record("z", 0, 0),
                record("later", 90, 2), record("b", 90, 1), record("a", 90, 1),
                record("max", Integer.MAX_VALUE, 3)));
        rows.sort(ScoreRecord.ORDER);
        check(rows.get(0).id.equals("max") && rows.get(4).id.equals("z"), "score descending without overflow");
        check(rows.get(1).id.equals("a") && rows.get(2).id.equals("b")
                && rows.get(3).id.equals("later"), "ties use time then identity");
        System.out.println("PASS " + checks + " rank model assertions (no device or database execution)");
    }
}
