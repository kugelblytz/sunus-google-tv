package de.kugelblytz.sunustv;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.projection.*;
import android.os.*;
import java.io.IOException;
import java.util.concurrent.*;

public final class AudioService extends Service {
    private static final String STOP = "de.kugelblytz.sunustv.STOP";
    private static final ExecutorService sessions = Executors.newSingleThreadExecutor();
    static volatile boolean running;
    static volatile String status;
    private volatile boolean cancelled;
    private volatile PcmServer current;
    private volatile Capture capture;
    private volatile Thread worker;
    private MediaProjection projection;
    private boolean started;
    private volatile boolean standby;
    private boolean listening;
    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent i) {
            standby = Intent.ACTION_SCREEN_OFF.equals(i.getAction());
            if (standby) {
                status = "Standby · Warte auf die Box";
                cancelAudio();
            }
        }
    };
    private final Handler main = new Handler(Looper.getMainLooper());

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("sunus_tv", MODE_PRIVATE);
    }

    static void start(Context c, Intent consent) {
        Intent i = new Intent(c, AudioService.class);
        if (consent != null) i.putExtra("consent", consent);
        try {
            c.startForegroundService(i);
        } catch (RuntimeException error) {
            prefs(c).edit().putBoolean("wanted", false)
                    .putString("message", "Android hat den Start blockiert. Bitte erneut einschalten.").apply();
        }
    }

    static void stop(Context c) {
        prefs(c).edit().putBoolean("wanted", false).putString("message", "Aus").apply();
        c.stopService(new Intent(c, AudioService.class));
    }

    private Notification notification(boolean local) {
        String channel = "tv_audio";
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(channel, "TV-Ton", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, TvActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, AudioService.class)
                .setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_stat_logo)
                .setContentTitle("Sunus TV · " + (local ? "Lokales ADB" : "Standardmodus"))
                .setContentText("TV-Ton an " + prefs(this).getString("name", "Sonos"))
                .setOngoing(true).setContentIntent(open)
                .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null, "Stopp", stop).build())
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE).build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) {
            finishSession("Aus");
            return START_NOT_STICKY;
        }
        if (started || cancelled) return START_NOT_STICKY;
        started = true;
        SharedPreferences p = prefs(this);
        boolean local = p.getBoolean("local", false);
        Intent data = intent.getParcelableExtra("consent", Intent.class);
        if (!Policy.canStart(p.getString("id", ""), local, p.getBoolean("paired", false), data != null)) {
            finishSession("Bitte Lampe und Freigabe prüfen.");
            return START_NOT_STICKY;
        }
        try {
            startForeground(21, notification(local), local ? ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    : ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            if (local) {
                IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
                filter.addAction(Intent.ACTION_SCREEN_ON);
                registerReceiver(power, filter, RECEIVER_NOT_EXPORTED);
                listening = true;
                standby = !getSystemService(PowerManager.class).isInteractive();
            } else {
                projection = getSystemService(MediaProjectionManager.class)
                        .getMediaProjection(Activity.RESULT_OK, data);
                projection.registerCallback(new MediaProjection.Callback() {
                    @Override public void onStop() { finishSession("Android hat die Freigabe beendet."); }
                }, main);
            }
            p.edit().putBoolean("wanted", true).putString("message", "Sitzung beendet. Erneut einschalten.").apply();
            running = true;
            status = "Verbinde …";
            sessions.execute(this::runSession);
        } catch (RuntimeException e) { finishSession("Start fehlgeschlagen. Freigabe prüfen."); }
        return START_NOT_STICKY;
    }

    private void runSession() {
        worker = Thread.currentThread();
        String reason = "Lampe nicht erreichbar. Netzwerk prüfen.";
        SharedPreferences p = prefs(this);
        String id = p.getString("id", "");
        String previousUrl = null;
        int failures = 0;
        try {
            while (Policy.retry(failures, cancelled)) {
                while (standby && !cancelled) {
                    status = "Standby · Warte auf die Box";
                    Thread.sleep(500);
                    failures = 0;
                }
                if (failures > 0) {
                    status = reason + " · Neuer Versuch " + failures + "/4";
                    Thread.sleep(1500L << (failures - 1));
                }
                if (cancelled) break;
                status = "Suche die gespeicherte Lampe …";
                Speaker lamp = null;
                PcmServer server = null;
                Capture audio = null;
                boolean linked = false;
                String step = "Geräteinfo";
                try {
                    lamp = Speaker.resolve(p.getString("ip", ""), id);
                    if (cancelled || standby) continue;
                    if (previousUrl != null && !lamp.owns(previousUrl)) {
                        reason = "Andere Sonos-Quelle aktiv. Übertragung beendet.";
                        break;
                    }
                    p.edit().putString("ip", lamp.ip.getHostAddress()).apply();
                    step = "WAV-Server auf der Box";
                    current = server = new PcmServer(lamp.ip);
                    capture = audio = new Capture(server);
                    if (standby || cancelled || audio.cancelled()) continue;
                    status = projection == null ? "Verbinde lokales ADB …" : "Starte Wiedergabeaufnahme …";
                    try {
                        audio.start(this, projection);
                    } catch (Exception | LinkageError error) {
                        if (standby || cancelled || audio.cancelled()) continue;
                        reason = projection == null ? "ADB nicht verfügbar. Debugging und Kopplung prüfen oder Standard wählen."
                                : "Aufnahme abgelehnt. Bitte erneut freigeben.";
                        break;
                    }
                    if (cancelled || standby) continue;
                    if (previousUrl != null && !lamp.owns(previousUrl)) {
                        reason = "Andere Sonos-Quelle aktiv.";
                        break;
                    }
                    if (cancelled || standby || audio.cancelled()) continue;
                    step = "Wiedergabestart";
                    status = "Lampe startet die Wiedergabe …";
                    linked = true;
                    lamp.play(server.url);
                    previousUrl = server.url;
                    long since = System.nanoTime();
                    while (!cancelled && !standby) {
                        Thread.sleep(1500);
                        if (cancelled || standby) break;
                        if (!lamp.owns(server.url)) {
                            reason = "Andere Sonos-Quelle aktiv. Übertragung beendet.";
                            break;
                        }
                        long now = System.nanoTime();
                        if (audio.ended || now - Math.max(since, audio.lastFrame) > 6_000_000_000L) {
                            reason = "Aufnahme beendet. Freigabe oder ADB prüfen.";
                            break;
                        }
                        String transport = lamp.transportState();
                        if ("STOPPED".equals(transport) && now - since > 5_000_000_000L)
                            throw new Speaker.Problem(server.lastWrite == 0 ? "Sonos STOPPED · Kein Abruf" : "Sonos STOPPED · Abruf beendet", true);
                        if (now - Math.max(since, server.lastWrite) > 15_000_000_000L)
                            throw new Speaker.Problem(server.lastWrite == 0 ? "Lampe ruft den Stream nicht ab" : "Stream zur Lampe unterbrochen", true);
                        if (now - since > 30_000_000_000L) failures = 0;
                        status = server.lastWrite == 0 ? "Warte auf Abruf durch die Lampe …" :
                                audio.lastSound != 0 && now - audio.lastSound < 3_000_000_000L
                                        ? "Ein · Tonsignal vorhanden" : "Ein · Momentan kein Tonsignal";
                    }
                    if (standby || audio.cancelled()) continue;
                    break;
                } catch (IOException error) {
                    failures++;
                    reason = Speaker.explain(error, step);
                    if (error instanceof Speaker.Problem problem && !problem.retry) break;
                } finally {
                    if (server != null) server.close();
                    current = null;
                    capture = null;
                    if (audio != null) audio.close();
                    if (linked) {
                        Thread.interrupted();
                        try { lamp.stopIfOwned(server.url); } catch (IOException ignored) {}
                    }
                }
            }
        } catch (InterruptedException ignored) {
        } catch (RuntimeException error) {
            reason = "Verbindung fehlgeschlagen. Bitte erneut versuchen.";
        } finally {
            worker = null;
            String message = reason;
            main.post(() -> finishSession(message));
        }
    }

    private void finishSession(String message) {
        if (cancelled) return;
        prefs(this).edit().putBoolean("wanted", false).putString("message", message).apply();
        shutdown();
        stopSelf();
    }

    private void cancelAudio() {
        Capture audio = capture;
        if (audio != null) audio.cancel();
        PcmServer server = current;
        if (server != null) server.close();
    }

    private void shutdown() {
        if (cancelled) return;
        cancelled = true;
        running = false;
        Thread t = worker;
        if (t != null) t.interrupt();
        if (listening) unregisterReceiver(power);
        cancelAudio();
        if (projection != null) projection.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
    }

    @Override public void onDestroy() { shutdown(); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
