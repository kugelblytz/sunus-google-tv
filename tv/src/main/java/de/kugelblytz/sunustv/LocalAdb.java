package de.kugelblytz.sunustv;

import android.content.Context;
import de.tomkainz.sonoslive.adb.AdbKeyManager;
import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.android.AdbMdns;
import org.lsposed.hiddenapibypass.HiddenApiBypass;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

final class LocalAdb implements Closeable {
    private static final String LOCAL = "127.0.0.1";
    private final AbsAdbConnectionManager manager;
    private volatile AdbStream stream;
    private volatile boolean closed;
    private volatile long lastRead = System.nanoTime();
    private volatile boolean cancelled;

    void cancel() { cancelled = true; }

    void received() { lastRead = System.nanoTime(); }

    private static synchronized AbsAdbConnectionManager client(Context context) throws Exception {
        // Required by the upstream library. Only initialize it when the user chooses local ADB.
        HiddenApiBypass.addHiddenApiExemptions("L");
        AbsAdbConnectionManager manager = AdbKeyManager.getInstance(context);
        manager.setTimeout(5000, TimeUnit.MILLISECONDS);
        return manager;
    }

    private static int find(Context context, String type) throws Exception {
        CountDownLatch found = new CountDownLatch(1);
        AtomicInteger port = new AtomicInteger();
        AdbMdns mdns = new AdbMdns(context, type, (host, value) -> {
            if (value > 0 && value <= 65535) {
                port.set(value);
                found.countDown();
            }
        });
        mdns.start();
        try {
            if (!found.await(5, TimeUnit.SECONDS)) throw new IOException("ADB discovery timed out");
            return port.get();
        } finally { mdns.stop(); }
    }

    static boolean pair(Context context, String code) throws Exception {
        if (!Policy.validCode(code)) return false;
        int port = find(context, AdbMdns.SERVICE_TYPE_TLS_PAIRING);
        return client(context).pair(LOCAL, port, code);
    }

    LocalAdb(Context context) throws Exception {
        manager = client(context);
    }

    InputStream open(Context context) throws Exception {
        int port = find(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT);
        if (cancelled || closed || !manager.connect(LOCAL, port)) throw new IOException();
        String apk = context.getApplicationInfo().sourceDir;
        if (cancelled || closed || apk.contains("'")) throw new IOException();
        // Raw stdin and stdout. No user-controlled command, host, path or intent extra.
        stream = manager.openStream("exec:CLASSPATH='" + apk + "' app_process / " +
                TvRecorder.class.getName() + " 2>/dev/null");
        if (cancelled || closed) { stream.close(); throw new IOException(); }
        received();
        new Thread(this::pulse, "ADB session").start();
        InputStream input = new BufferedInputStream(stream.openInputStream(), 8192);
        StringBuilder header = new StringBuilder();
        while (header.length() < 80) {
            int b = input.read();
            if (b == -1) break;
            if (b == '\n' && Policy.validPcm(header.toString())) return input;
            if (b == '\n') break;
            header.append((char)b);
        }
        throw new IOException("No PCM");
    }

    private void pulse() {
        try {
            OutputStream out = stream.openOutputStream();
            while (!closed && !cancelled && System.nanoTime() - lastRead < 8_000_000_000L) {
                out.write(new byte[]{1});
                out.flush();
                Thread.sleep(1000);
            }
        } catch (Exception ignored) { /* stop the recorder on the next missing pulse */ }
    }

    @Override public synchronized void close() {
        closed = true;
        try { if (stream != null) stream.close(); } catch (Exception ignored) {}
        try { manager.disconnect(); } catch (Exception ignored) {}
    }
}
