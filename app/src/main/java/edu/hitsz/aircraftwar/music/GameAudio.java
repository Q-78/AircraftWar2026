package edu.hitsz.aircraftwar.music;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import edu.hitsz.aircraftwar.GameWorld;

/** Main-thread owner of audio; game thread only posts immutable events. */
public final class GameAudio implements GameWorld.Events {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MyMediaPlayer music;
    private final MySoundPool sounds;
    private final AudioManager audioManager;
    private final AudioFocusRequest focusRequest;
    private boolean active, enabled, focused, boss, ended, released;
    private volatile int generation;
    public GameAudio(Context context, boolean enabled) {
        this.enabled = enabled;
        Context app = context.getApplicationContext();
        AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        music = new MyMediaPlayer(app, attributes);
        sounds = new MySoundPool(app, attributes, handler);
        audioManager = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes).setOnAudioFocusChangeListener(change -> {
                    if (released) return;
                    focused = change == AudioManager.AUDIOFOCUS_GAIN;
                    if (!focused) generation++;
                    apply();
                }, handler).build();
    }
    private void apply() {
        boolean audible = active && enabled && focused && !released;
        sounds.setAudible(audible);
        music.select(audible && !ended ? (boss ? 1 : 0) : -1);
    }
    public void resume() {
        if (released) return;
        active = true;
        if (enabled) focused = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        Log.i("AWAudio", "resume enabled=" + enabled + " focus=" + focused); apply();
    }
    public void pause() {
        if (released) return;
        active = false; generation++; apply();
        audioManager.abandonAudioFocusRequest(focusRequest); focused = false;
        Log.i("AWAudio", "paused");
    }
    @Override public void onEvent(GameWorld.Event event) {
        int captured = generation;
        handler.post(() -> {
            if (released) return;
            Log.i("AWGame", "event=" + event);
            if (event == GameWorld.Event.BOSS_ENTER) boss = true;
            if (event == GameWorld.Event.BOSS_EXIT) boss = false;
            if (event == GameWorld.Event.GAME_OVER) {
                if (ended) return;
                ended = true;
            }
            apply();
            if (captured == generation) sounds.play(event);
        });
    }
    public void release() {
        if (released) return;
        pause(); released = true; handler.removeCallbacksAndMessages(null);
        music.release(); sounds.release(); Log.i("AWAudio", "released");
    }
}
