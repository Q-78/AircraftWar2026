package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import edu.hitsz.aircraftwar.rank.*;

/** UI state belongs to the main thread; all DAO work uses one background queue. */
public final class RankActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ScoreRecordDao dao;
    private RankAdapter adapter;
    private Difficulty difficulty;
    private TextView status;
    private boolean busy, destroyed;
    private int generation;
    private AlertDialog dialog, deleteDialog;
    private String draftId, draftName = "", draftScoreText = "";
    private int draftScore = -1;
    private long draftTime;
    private EditText nameInput, scoreInput;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_rank);
        dao = new SqliteScoreRecordDao(this);
        difficulty = Difficulty.parse(state == null
                ? getIntent().getStringExtra("difficulty") : state.getString("difficulty"));
        status = findViewById(R.id.rank_status);
        adapter = new RankAdapter(this, this::confirmDelete);
        ListView list = findViewById(R.id.rank_list);
        list.setAdapter(adapter);
        list.setEmptyView(findViewById(R.id.rank_empty));
        Spinner spinner = findViewById(R.id.rank_difficulty);
        spinner.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item, new String[]{"简单", "普通", "困难"}));
        spinner.setSelection(difficulty.ordinal());
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                difficulty = Difficulty.values()[position];
                refresh();
            }
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        findViewById(R.id.rank_back).setOnClickListener(v -> finish());
        findViewById(R.id.rank_add).setOnClickListener(v -> {
            if (busy) return;
            draftId = UUID.randomUUID().toString();
            draftScore = -1;
            draftTime = System.currentTimeMillis();
            draftName = "";
            draftScoreText = "";
            showEntry();
        });
        findViewById(R.id.rank_retry).setOnClickListener(v -> refresh());
        if (state != null) {
            draftId = state.getString("draftId");
            draftName = state.getString("draftName", "");
            draftScore = state.getInt("draftScore", -1);
            draftTime = state.getLong("draftTime");
            draftScoreText = state.getString("draftScoreText", "");
        } else if (getIntent().hasExtra("score")) {
            draftId = getIntent().getStringExtra("record_id");
            if (draftId == null) draftId = UUID.randomUUID().toString();
            draftScore = Math.max(0, getIntent().getIntExtra("score", 0));
            draftTime = System.currentTimeMillis();
        }
        if (draftId != null) showEntry();
    }

    private void refresh() {
        if (destroyed) return;
        final int request = ++generation;
        final Difficulty selected = difficulty;
        status.setText("正在读取…");
        worker.execute(() -> {
            try {
                List<ScoreRecord> rows = dao.getAllRecords(selected);
                runOnUiThread(() -> {
                    if (destroyed || request != generation) return;
                    adapter.replace(rows);
                    status.setText(selected.label + " · " + rows.size() + " 条记录 · 分数从高到低");
                });
            } catch (Exception e) {
                android.util.Log.e("AWRank", "read failure", e);
                runOnUiThread(() -> {
                    if (destroyed || request != generation) return;
                    // A stale read must never unlock a newer write or relabel an old list.
                    status.setText("读取失败，列表未更新；请点击刷新重试");
                });
            }
        });
    }

    private void writeFailed(Exception e) {
        android.util.Log.e("AWRank", "write failure", e);
        runOnUiThread(() -> {
            if (destroyed) return;
            busy = false;
            status.setText("操作失败，请重试；列表未更新");
            Toast.makeText(this, "保存或删除失败，请重试", Toast.LENGTH_LONG).show();
            if (dialog != null && dialog.isShowing()) setSaving(false);
        });
    }

    private void confirmDelete(ScoreRecord record) {
        if (busy || (deleteDialog != null && deleteDialog.isShowing())) return;
        deleteDialog = new AlertDialog.Builder(this)
                .setTitle("删除记录？")
                .setMessage(record.name + " · " + record.score + " 分\n删除后无法恢复")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, which) -> {
                    busy = true;
                    worker.execute(() -> {
                        try {
                            dao.deleteRecord(record.id);
                            runOnUiThread(() -> {
                                if (destroyed) return;
                                busy = false;
                                refresh();
                            });
                        } catch (Exception e) { writeFailed(e); }
                    });
                }).show();
    }

    private void setSaving(boolean saving) {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!saving);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!saving);
        dialog.setCancelable(!saving);
        dialog.setCanceledOnTouchOutside(!saving);
        nameInput.setEnabled(!saving);
        scoreInput.setEnabled(!saving && draftScore < 0);
    }

    private void showEntry() {
        View form = getLayoutInflater().inflate(R.layout.dialog_score, null);
        nameInput = form.findViewById(R.id.entry_name);
        scoreInput = form.findViewById(R.id.entry_score);
        nameInput.setText(draftName);
        scoreInput.setText(draftScoreText);
        if (draftScore >= 0) {
            scoreInput.setText(String.valueOf(draftScore));
            scoreInput.setEnabled(false);
        }
        final Difficulty entryDifficulty = difficulty;
        dialog = new AlertDialog.Builder(this).setTitle(entryDifficulty.label + " · 添加成绩")
                .setView(form)
                .setNegativeButton("取消", (d, which) -> draftId = null)
                .setPositiveButton("保存", null).create();
        dialog.setOnCancelListener(d -> draftId = null);
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    if (busy) return;
                    String name = nameInput.getText().toString().trim();
                    if (name.isEmpty() || name.length() > 20) {
                        nameInput.setError("请输入 1–20 字的姓名");
                        return;
                    }
                    final int score;
                    try {
                        score = draftScore >= 0 ? draftScore
                                : Integer.parseInt(scoreInput.getText().toString().trim());
                        if (score < 0) throw new NumberFormatException();
                    } catch (NumberFormatException e) {
                        scoreInput.setError("请输入 0–2147483647 的整数");
                        return;
                    }
                    final ScoreRecord record = new ScoreRecord(draftId, name, score, draftTime, entryDifficulty);
                    busy = true;
                    setSaving(true);
                    worker.execute(() -> {
                        try {
                            dao.addRecord(record);
                            runOnUiThread(() -> {
                                if (destroyed) return;
                                busy = false;
                                draftId = null;
                                dialog.dismiss();
                                refresh();
                            });
                        } catch (Exception e) { writeFailed(e); }
                    });
                }));
        dialog.show();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("difficulty", difficulty.name());
        out.putString("draftId", draftId);
        out.putString("draftName", nameInput == null ? draftName : nameInput.getText().toString());
        out.putInt("draftScore", draftScore);
        out.putLong("draftTime", draftTime);
        out.putString("draftScoreText", scoreInput == null ? draftScoreText : scoreInput.getText().toString());
    }

    @Override protected void onDestroy() {
        destroyed = true;
        if (dialog != null) dialog.dismiss();
        if (deleteDialog != null) deleteDialog.dismiss();
        worker.execute(dao::close);
        worker.shutdown();
        super.onDestroy();
    }
}
