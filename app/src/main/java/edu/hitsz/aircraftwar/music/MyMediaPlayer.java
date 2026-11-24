package edu.hitsz.aircraftwar.music;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.util.Log;
import edu.hitsz.aircraftwar.R;

/** All methods and callbacks are confined to the main Looper by GameAudio. */
final class MyMediaPlayer {
    private final MediaPlayer[] players = new MediaPlayer[2];
    private final boolean[] ready = new boolean[2];
    private int wanted = -1;
    private boolean released;
    MyMediaPlayer(Context context, AudioAttributes attributes) {
        int[] resources = {R.raw.bgm, R.raw.bgm_boss};
        for (int i = 0; i < 2; i++) {
            final int index = i;
            MediaPlayer p = new MediaPlayer(); players[i] = p;
            try (AssetFileDescriptor fd = context.getResources().openRawResourceFd(resources[i])) {
                p.setAudioAttributes(attributes);
                p.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                p.setOnPreparedListener(player -> {
                    if (released) return;
                    ready[index] = true; player.setLooping(true); apply();
                });
                p.setOnErrorListener((player, what, extra) -> {
                    Log.e("AWAudio", "BGM error " + index + ": " + what + "/" + extra);
                    ready[index] = false; player.release(); players[index] = null; return true;
                });
                p.prepareAsync();
            } catch (Exception e) {
                Log.e("AWAudio", "BGM load failed " + index, e);
                p.release(); players[i] = null;
            }
        }
    }
    void select(int track) { if (!released) { wanted = track; apply(); } }
    private void apply() {
        // Pause the previous track before starting another, even if callbacks arrive out of order.
        for (int i = 0; i < 2; i++) if (ready[i] && i != wanted && players[i].isPlaying()) {
            players[i].pause(); Log.i("AWAudio", "bgm pause=" + i + " position=" + players[i].getCurrentPosition());
        }
        if (wanted >= 0 && ready[wanted] && !players[wanted].isPlaying()) {
            players[wanted].start(); Log.i("AWAudio", "bgm start=" + wanted + " position=" + players[wanted].getCurrentPosition());
        }
    }
    void release() {
        if (released) return;
        released = true;
        for (MediaPlayer p : players) if (p != null) p.release();
    }
}
