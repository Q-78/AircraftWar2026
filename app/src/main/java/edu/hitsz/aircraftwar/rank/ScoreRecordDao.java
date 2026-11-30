package edu.hitsz.aircraftwar.rank;
import java.util.List;
import edu.hitsz.aircraftwar.Difficulty;
/** Both implementations share ordering, identity, validation and duplicate semantics. Call off the UI thread. */
public interface ScoreRecordDao extends AutoCloseable {
    List<ScoreRecord> getAllRecords(Difficulty difficulty) throws Exception;
    void addRecord(ScoreRecord record) throws Exception;
    void deleteRecord(String id) throws Exception;
    @Override void close();
}
