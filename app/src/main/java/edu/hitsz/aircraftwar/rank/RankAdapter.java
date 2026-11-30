package edu.hitsz.aircraftwar.rank;
import android.content.Context;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;
import edu.hitsz.aircraftwar.R;

public final class RankAdapter extends BaseAdapter {
    public interface DeleteAction { void delete(ScoreRecord record); }
    private final LayoutInflater inflater;
    private final DeleteAction delete;
    private final List<ScoreRecord> rows=new ArrayList<>();
    private final DateFormat date=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT);
    public RankAdapter(Context context, DeleteAction action) { inflater=LayoutInflater.from(context); delete=action; }
    public void replace(List<ScoreRecord> values) { rows.clear(); rows.addAll(values); notifyDataSetChanged(); }
    public int getCount() { return rows.size(); }
    public ScoreRecord getItem(int position) { return rows.get(position); }
    public long getItemId(int position) { return position; }
    private static final class Holder {
        TextView rank,name,score,time; Button remove;
        Holder(View v) { rank=v.findViewById(R.id.rank_number); name=v.findViewById(R.id.rank_name); score=v.findViewById(R.id.rank_score); time=v.findViewById(R.id.rank_time); remove=v.findViewById(R.id.rank_delete); }
    }
    public View getView(int position,View convertView,ViewGroup parent) {
        if(convertView==null) { convertView=inflater.inflate(R.layout.row_rank,parent,false); convertView.setTag(new Holder(convertView)); }
        Holder h=(Holder)convertView.getTag(); ScoreRecord r=getItem(position);
        h.rank.setText(String.valueOf(position+1)); h.name.setText(r.name); h.score.setText(String.valueOf(r.score)); h.time.setText(date.format(new Date(r.time)));
        convertView.setBackgroundColor(position==0?Color.rgb(255,241,194):Color.WHITE);
        h.remove.setContentDescription("删除 "+r.name+" 的 "+r.score+" 分记录");
        h.remove.setOnClickListener(v -> delete.delete(r)); // Capture immutable identity, not a recycled row index.
        return convertView;
    }
}
