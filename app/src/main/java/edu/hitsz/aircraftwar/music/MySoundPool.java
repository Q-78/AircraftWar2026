package edu.hitsz.aircraftwar.music;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import edu.hitsz.aircraftwar.GameWorld.Event;
import edu.hitsz.aircraftwar.R;

final class MySoundPool {
    private final SoundPool pool;
    private final Map<Event, Integer> ids = new HashMap<>();
    private final Set<Integer> ready = new HashSet<>();
    private final Map<Event, Long> pending = new HashMap<>();
    private final int[] streams = new int[8];
    private int streamIndex;
    private boolean released, audible;
    MySoundPool(Context context, AudioAttributes attributes, Handler handler) {
        pool = new SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attributes).build();
        pool.setOnLoadCompleteListener((p, id, status) -> handler.post(() -> {
            if (released) return;
            if (status != 0) { Log.e("AWAudio", "Sound load failed=" + id); return; }
            ready.add(id); Log.i("AWAudio", "sound loaded=" + id);
            for (Event e : Event.values()) if (ids.containsKey(e) && ids.get(e) == id && pending.containsKey(e)) {
                long at = pending.remove(e);
                if (audible && (e == Event.GAME_OVER || SystemClock.uptimeMillis() - at < 500)) play(e);
            }
        }));
        ids.put(Event.HIT, pool.load(context, R.raw.bullet_hit, 1));
        ids.put(Event.SUPPLY, pool.load(context, R.raw.get_supply, 1));
        ids.put(Event.BOMB, pool.load(context, R.raw.bomb_explosion, 1));
        ids.put(Event.GAME_OVER, pool.load(context, R.raw.game_over, 1));
    }
    void setAudible(boolean value) {
        audible = value;
        if (!value) {
            pending.clear();
            for (int stream : streams) if (stream != 0) pool.stop(stream);
        }
    }
    void play(Event event) {
        if (released || !audible || !ids.containsKey(event)) return;
        int id = ids.get(event);
        if (!ready.contains(id)) { pending.put(event, SystemClock.uptimeMillis()); return; }
        int stream = pool.play(id, 1, 1, event == Event.GAME_OVER ? 2 : 1, 0, 1);
        streams[streamIndex++ % streams.length] = stream;
        Log.i("AWAudio", "sound=" + event + " stream=" + stream);
    }
    void release() {
        if (released) return;
        setAudible(false); released = true; pool.release();
    }
}
