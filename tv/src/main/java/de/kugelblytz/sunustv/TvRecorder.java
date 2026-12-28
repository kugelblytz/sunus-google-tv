package de.kugelblytz.sunustv;

import de.tomkainz.sonoslive.shell.SubmixRecorder;
import java.io.*;

/** Entry point only for the local ADB audio session. Never keep a redirect after its owner dies. */
public final class TvRecorder {
    private static volatile long lastPulse = System.nanoTime();

    public static void main(String[] args) {
        new Thread(() -> {
            try {
                InputStream in = new FileInputStream(FileDescriptor.in);
                while (in.read() == 1) lastPulse = System.nanoTime();
            } catch (IOException ignored) {}
            System.exit(0);
        }, "Session lifetime").start();
        new Thread(() -> {
            while (System.nanoTime() - lastPulse < 5_000_000_000L) {
                try { Thread.sleep(500); } catch (InterruptedException e) { break; }
            }
            System.exit(0);
        }, "Session timeout").start();
        SubmixRecorder.main(args);
        System.exit(0);
    }
}
