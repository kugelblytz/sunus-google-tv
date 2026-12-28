package de.kugelblytz.sunustv;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.UUID;

public final class PairReply extends BroadcastReceiver {
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static String token;
    private static long deadline;
    private static final int NOTICE = 34;
    private static final String CODE = "pair_code";

    @android.annotation.SuppressLint("MissingPermission")
    static void begin(Context c) {
        Context app = c.getApplicationContext();
        cancel(app);
        NotificationManager notifications = c.getSystemService(NotificationManager.class);
        if (!notifications.areNotificationsEnabled()) {
            message(c, "Für die Kopplung Benachrichtigungen erlauben oder Standard wählen.");
            return;
        }
        String nonce = token = UUID.randomUUID().toString();
        deadline = SystemClock.elapsedRealtime() + 120000;
        String channel = "tv_pair";
        notifications.createNotificationChannel(new NotificationChannel(channel, "ADB-Kopplung", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent reply = PendingIntent.getBroadcast(c, 9, new Intent(c, PairReply.class).setAction(nonce),
                PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_MUTABLE);
        Notification.Action input = new Notification.Action.Builder((android.graphics.drawable.Icon)null, "Code eingeben", reply)
                .addRemoteInput(new RemoteInput.Builder(CODE).setLabel("6-stelliger Code").build()).build();
        notifications.notify(NOTICE, new Notification.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat_logo).setContentTitle("Sunus TV · Lokales ADB")
                .setContentText("Kopplungsdialog offen lassen und hier den Code eingeben.")
                .setVisibility(Notification.VISIBILITY_SECRET).setTimeoutAfter(120000).addAction(input).build());
        message(c, "Code in der Benachrichtigung eingeben. Keine Antwortfunktion? Standard wählen.");
        ui.postDelayed(() -> {
            if (nonce.equals(token)) {
                cancel(app);
                message(app, "Kopplung abgelaufen. Erneut versuchen oder Standard wählen.");
            }
        }, 120000);
    }

    static void cancel(Context c) {
        token = null;
        c.getSystemService(NotificationManager.class).cancel(NOTICE);
    }

    static void message(Context c, String text) {
        AudioService.prefs(c).edit().putString("message", text).apply();
    }

    @Override public void onReceive(Context c, Intent i) {
        String nonce = token;
        if (nonce == null || !nonce.equals(i.getAction()) || SystemClock.elapsedRealtime() > deadline) return;
        Bundle results = RemoteInput.getResultsFromIntent(i);
        String code = results == null ? "" : results.getCharSequence(CODE, "").toString().trim();
        c.getSystemService(NotificationManager.class).cancel(NOTICE);
        if (!Policy.validCode(code)) {
            cancel(c);
            message(c, "Sechs Ziffern erforderlich. Kopplung erneut starten.");
            return;
        }
        Context app = c.getApplicationContext();
        message(app, "Kopplung wird geprüft …");
        PendingResult result = goAsync();
        new Thread(() -> {
            boolean ok = false;
            try { ok = LocalAdb.pair(app, code); } catch (Exception | LinkageError ignored) {}
            boolean paired = ok;
            ui.post(() -> {
                if (nonce.equals(token)) {
                    cancel(app);
                    AudioService.prefs(app).edit().putBoolean("paired", paired).putBoolean("local", paired)
                            .putString("message", paired ? "Gekoppelt. Jetzt einschalten." :
                                    "Kopplung fehlgeschlagen. Dialog offen lassen oder Standard wählen.").apply();
                }
                result.finish();
            });
        }, "TV pairing").start();
    }
}
