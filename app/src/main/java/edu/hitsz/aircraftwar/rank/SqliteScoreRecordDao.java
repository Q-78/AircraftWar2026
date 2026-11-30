package edu.hitsz.aircraftwar.rank;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;
import edu.hitsz.aircraftwar.Difficulty;

public final class SqliteScoreRecordDao implements ScoreRecordDao {
    private final SQLiteOpenHelper helper;
    public SqliteScoreRecordDao(Context context) {
        helper=new SQLiteOpenHelper(context.getApplicationContext(),"rank.db",null,1) {
            public void onCreate(SQLiteDatabase db) {
                db.execSQL("CREATE TABLE rank (_id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL CHECK(length(name) BETWEEN 1 AND 20), score INTEGER NOT NULL CHECK(score>=0), time INTEGER NOT NULL, difficulty TEXT NOT NULL CHECK(difficulty IN ('EASY','NORMAL','HARD')))");
                db.execSQL("CREATE INDEX rank_order ON rank(difficulty,score DESC,time,_id)");
            }
            public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion) {
                // Future versions must provide an explicit migration; never silently delete scores.
                throw new IllegalStateException("缺少数据库升级方案："+oldVersion+" -> "+newVersion);
            }
        };
    }
    public List<ScoreRecord> getAllRecords(Difficulty d) {
        List<ScoreRecord> rows=new ArrayList<>();
        try(Cursor c=helper.getReadableDatabase().query("rank",new String[]{"_id","name","score","time","difficulty"},"difficulty=?",new String[]{d.name()},null,null,"score DESC, time ASC, _id ASC")) {
            while(c.moveToNext()) rows.add(new ScoreRecord(c.getString(0),c.getString(1),c.getInt(2),c.getLong(3),Difficulty.valueOf(c.getString(4))));
        }
        return rows;
    }
    public void addRecord(ScoreRecord r) {
        SQLiteDatabase db=helper.getWritableDatabase(); db.beginTransaction();
        try {
            try(Cursor c=db.query("rank",new String[]{"_id"},"_id=?",new String[]{r.id},null,null,null)) {
                if(c.moveToFirst()) { db.setTransactionSuccessful(); return; }
            }
            ContentValues v=new ContentValues(); v.put("_id",r.id); v.put("name",r.name); v.put("score",r.score); v.put("time",r.time); v.put("difficulty",r.difficulty.name());
            db.insertOrThrow("rank",null,v); db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    public void deleteRecord(String id) { helper.getWritableDatabase().delete("rank","_id=?",new String[]{id}); }
    public void close() { helper.close(); }
}
