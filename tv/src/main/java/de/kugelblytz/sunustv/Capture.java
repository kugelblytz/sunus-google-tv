package de.kugelblytz.sunustv;

import android.content.Context;
import android.media.*;
import android.media.projection.MediaProjection;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class Capture implements Closeable {
    private final PcmServer server;
    private final AtomicBoolean closed = new AtomicBoolean();
    private AudioRecord record;
    private volatile LocalAdb adb;
    private volatile boolean cancelled;

    boolean cancelled() { return cancelled; }

    void cancel() {
        cancelled = true;
        LocalAdb session = adb;
        if (session != null) session.cancel();
    }
    private InputStream input;
    volatile long lastFrame, lastSound;
    volatile boolean ended;

    Capture(PcmServer server) { this.server = server; }

    @android.annotation.SuppressLint("MissingPermission") // Activity requests RECORD_AUDIO before projection.
    void start(Context context, MediaProjection projection) throws Exception {
        if (projection == null) {
            adb = new LocalAdb(context);
            if (cancelled) throw new IOException();
            input = adb.open(context);
        } else {
            AudioPlaybackCaptureConfiguration config = new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
            AudioFormat format = new AudioFormat.Builder().setSampleRate(48000)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
            record = new AudioRecord.Builder().setAudioPlaybackCaptureConfig(config)
                    .setAudioFormat(format).build();
            record.startRecording();
            if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException();
        }
        new Thread(this::read, "TV audio").start();
    }

    private void read() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
        byte[] frame = new byte[4096];
        try {
            while (!cancelled && !closed.get()) {
                int count;
                if (input != null) {
                    count = 0;
                    while (count < frame.length) {
                        int n = input.read(frame, count, frame.length - count);
                        if (n <= 0) return;
                        count += n;
                    }
                    adb.received();
                } else {
                    count = record.read(frame, 0, frame.length);
                    if (count <= 0) return;
                }
                lastFrame = System.nanoTime();
                for (int i = 1; i < count; i += 2) {
                    if (frame[i] != 0 && frame[i] != -1) { lastSound = lastFrame; break; }
                }
                if (!closed.get()) server.publish(frame, count);
            }
        } catch (IOException | RuntimeException ignored) {
        } finally { ended = true; }
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        if (adb != null) adb.close();
        if (record != null) {
            try { record.stop(); } catch (IllegalStateException ignored) {}
            record.release();
        }
    }
}
