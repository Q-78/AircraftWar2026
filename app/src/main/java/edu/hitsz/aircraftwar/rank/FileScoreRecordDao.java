package edu.hitsz.aircraftwar.rank;
import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import edu.hitsz.aircraftwar.Difficulty;
/** File-storage stage retained for comparison; JSON safely preserves commas and Chinese names. */
public final class FileScoreRecordDao implements ScoreRecordDao {
    private static final Object LOCK = new Object();
    private final AtomicFile file;
    public FileScoreRecordDao(Context context) { file=new AtomicFile(new File(context.getApplicationContext().getFilesDir(), "rank.json")); }
    private List<ScoreRecord> read() throws Exception {
        List<ScoreRecord> rows=new ArrayList<>();
        byte[] bytes;
        try { bytes=file.readFully(); } catch (FileNotFoundException e) { return rows; }
        JSONArray array=new JSONArray(new String(bytes, StandardCharsets.UTF_8));
        for(int i=0;i<array.length();i++) {
            JSONObject o=array.getJSONObject(i);
            rows.add(new ScoreRecord(o.getString("id"),o.getString("name"),o.getInt("score"),o.getLong("time"),Difficulty.valueOf(o.getString("difficulty"))));
        }
        return rows;
    }
    private void write(List<ScoreRecord> rows) throws Exception {
        JSONArray array=new JSONArray();
        for(ScoreRecord r:rows) array.put(new JSONObject().put("id",r.id).put("name",r.name).put("score",r.score).put("time",r.time).put("difficulty",r.difficulty.name()));
        FileOutputStream out=null;
        try { out=file.startWrite(); out.write(array.toString().getBytes(StandardCharsets.UTF_8)); file.finishWrite(out); }
        catch(Exception e) { if(out!=null) file.failWrite(out); throw e; }
    }
    public List<ScoreRecord> getAllRecords(Difficulty d) throws Exception {
        synchronized(LOCK) { List<ScoreRecord> rows=read(); rows.removeIf(r -> r.difficulty!=d); rows.sort(ScoreRecord.ORDER); return rows; }
    }
    public void addRecord(ScoreRecord r) throws Exception {
        synchronized(LOCK) { List<ScoreRecord> rows=read(); for(ScoreRecord old:rows) if(old.id.equals(r.id)) return; rows.add(r); write(rows); }
    }
    public void deleteRecord(String id) throws Exception {
        synchronized(LOCK) { List<ScoreRecord> rows=read(); rows.removeIf(r -> r.id.equals(id)); write(rows); }
    }
    public void close() { }
}
