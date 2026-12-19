package cn.ddsleep.probe;

import android.content.*;
import android.media.*;
import android.os.*;
import java.util.*;

final class Sound {
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final List<String> sources;
    private final Runnable started;
    private final Runnable failure, interrupted;
    private final float maxGain;
    private int next;
    private MediaPlayer player;
    private AudioFocusRequest request;
    private boolean closed, playing;
    private final AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();

    Sound(Context context, List<String> urls, int percent, Runnable onStarted, Runnable onFailure, Runnable onInterrupted) {
        this.context = context;
        audio = context.getSystemService(AudioManager.class);
        sources = urls;
        maxGain = Math.min(100, Math.max(1, percent)) / 100f;
        started = onStarted;
        failure = onFailure;
        interrupted = onInterrupted;
    }
    void begin() {
        if (closed) return;
        if (next >= sources.size()) {
            Probe.note(context, "没有可用的公开音源，未播放");
            failure.run();
            return;
        }
        MediaPlayer p = new MediaPlayer();
        player = p;
        try {
            p.setAudioAttributes(attrs);
            p.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
            p.setVolume(0f, 0f);
            p.setOnPreparedListener(mp -> {
                if (player != mp || closed) return;
                main.removeCallbacksAndMessages(null);
                try {
                    request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(attrs).setOnAudioFocusChangeListener(change -> {
                                if (change < 0 && !closed) {
                                    interrupted.run();
                                }
                            }, main).build();
                    if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                        interrupted.run();
                        return;
                    }
                    mp.start();
                    playing = true;
                    started.run();
                    if (!closed) fade(1);
                } catch (RuntimeException e) {
                    Probe.note(context, "播放器启动失败");
                    failure.run();
                }
            });
            p.setOnErrorListener((mp, what, extra) -> {
                if (player == mp && !closed) {
                    Probe.note(context, "音频错误 " + what + "/" + extra);
                    retryOrStop(mp);
                }
                return true;
            });
            p.setOnCompletionListener(mp -> {
                if (mp == player && !closed) {
                    Probe.note(context, "直播流已结束");
                    failure.run();
                }
            });
            String uri = sources.get(next++);
            p.setDataSource(uri);
            p.prepareAsync();
            main.postDelayed(() -> retryOrStop(p), 20_000L);
        } catch (Exception ignored) { retryOrStop(p); }
    }
    private void retryOrStop(MediaPlayer p) {
        if (player != p || closed) return;
        main.removeCallbacksAndMessages(null);
        player = null;
        p.release();
        if (playing) failure.run();
        else main.post(this::begin);
    }
    private void fade(int step) {
        if (closed || player == null) return;
        float gain = maxGain * step / 40f;
        player.setVolume(gain, gain);
        if (step < 40) main.postDelayed(() -> fade(step + 1), 500L);
    }
    void close() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (player != null) { player.release(); player = null; }
        if (request != null) audio.abandonAudioFocusRequest(request);
    }
}
