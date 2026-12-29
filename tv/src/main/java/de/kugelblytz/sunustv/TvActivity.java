package de.kugelblytz.sunustv;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public final class TvActivity extends Activity {
    private static final int NOTICE = 10, AUDIO = 11, SHARE = 12;
    private static final int MINT = 0xff79efd2, DARK = 0xff101923, LIGHT = 0xffc4d2de;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private SharedPreferences p;
    private TextView room, state, volume;
    private Button toggle, select, mode, unlink, minus, plus, diagnose;
    private boolean searching, changing, awaiting;

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        parent.addView(row);
        return row;
    }

    private TextView text(LinearLayout parent, String label, int size, int color) {
        TextView t = new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setText(label);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(dp(6), dp(3), dp(6), dp(3));
        parent.addView(t);
        return t;
    }

    private void style(Button b, boolean focus) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(focus ? MINT : 0xff263646);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setTextColor(focus ? DARK : Color.WHITE);
    }

    private Button button(LinearLayout parent, String label, int width, Runnable click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setFocusable(true);
        b.setOnFocusChangeListener((v, focus) -> style(b, focus));
        style(b, false);
        b.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(width), dp(50));
        lp.setMargins(dp(5), dp(5), dp(5), dp(5));
        parent.addView(b, lp);
        return b;
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        p = AudioService.prefs(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(DARK);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(20), dp(24), dp(20));
        scroll.addView(root);
        text(root, "SUNUS   /   TV     0.1.1", 15, MINT).setLetterSpacing(.15f);
        room = text(root, "", 27, Color.WHITE);
        room.setMaxLines(2);
        state = text(root, "", 16, LIGHT);
        state.setMinHeight(dp(52));
        toggle = button(root, "Einschalten", 330, this::toggle);
        toggle.setOnKeyListener((v, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) adjust(key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            return true;
        });
        LinearLayout sound = row(root);
        minus = button(sound, "−", 66, () -> adjust(-1));
        volume = text(sound, "Lautstärke  –", 16, LIGHT);
        volume.setWidth(dp(178));
        plus = button(sound, "+", 66, () -> adjust(1));
        diagnose = button(root, "Verbindung prüfen", 330, () -> adjust(0));
        LinearLayout setup = row(root);
        select = button(setup, "Lampe wählen", 180, this::search);
        mode = button(setup, "Tonquelle", 230, this::choose);
        unlink = button(setup, "ADB trennen", 160, this::unlink);
        text(root, "←  →   Lautstärke am Hauptschalter     ·     Home öffnet deine Apps", 14, LIGHT);
        text(root, "Nur im privaten Heimnetz verwenden. Die Lampe empfängt den Ton unverschlüsselt.", 13, LIGHT);
        setContentView(scroll);
        render();
        toggle.requestFocus();
        if (!AudioService.running && !id().isEmpty()) adjust(0);
    }

    private String id() { return p.getString("id", ""); }

    private void render() {
        boolean on = AudioService.running;
        boolean lamp = !id().isEmpty();
        boolean local = p.getBoolean("local", false);
        room.setText(lamp ? p.getString("name", "") : "Deine SYMFONISK verbinden");
        state.setText(on ? AudioService.status : searching ? "Suche Sonos im Heimnetz …" :
                p.getString("message", "Wähle zuerst deine Lampe und danach den Aufnahmemodus."));
        toggle.setText(on ? "Ausschalten" : lamp ? "Einschalten" : "Lampe suchen");
        mode.setText(local ? "Modus · Lokales ADB" : "Modus · Standard");
        unlink.setVisibility(p.getBoolean("paired", false) ? View.VISIBLE : View.GONE);
        for (Button b : new Button[]{select, mode, unlink}) {
            b.setEnabled(!on && !searching && !awaiting);
            b.setAlpha(b.isEnabled() ? 1f : .45f);
        }
        diagnose.setEnabled(lamp && !changing && !searching && !awaiting && !on);
        diagnose.setAlpha(diagnose.isEnabled() ? 1f : .45f);
        minus.setEnabled(lamp);
        plus.setEnabled(lamp);
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() { render(); ui.postDelayed(this, 500); }
    };
    @Override public void onResume() { super.onResume(); refresh.run(); }
    @Override public void onPause() { ui.removeCallbacks(refresh); super.onPause(); }
    @Override public void onDestroy() { io.shutdownNow(); super.onDestroy(); }

    private void search() {
        if (searching || AudioService.running || awaiting) return;
        searching = true;
        render();
        io.execute(() -> {
            List<Speaker> found = new ArrayList<>();
            try { found.addAll(Speaker.discover()); } catch (Exception ignored) {}
            ui.post(() -> {
                searching = false;
                if (isFinishing() || isDestroyed() || AudioService.running) return;
                if (found.isEmpty()) { PairReply.message(this, "Keine Lampe gefunden. Gemeinsames Heimnetz prüfen."); return; }
                String[] labels = new String[found.size()];
                for (int i = 0; i < labels.length; i++) labels[i] = found.get(i).name;
                new AlertDialog.Builder(this).setTitle("Einzelne Lampe wählen").setItems(labels, (d, index) -> {
                    Speaker lamp = found.get(index);
                    p.edit().putString("id", lamp.id).putString("name", lamp.name)
                            .putString("ip", lamp.ip.getHostAddress()).putString("message", "Aus").apply();
                    render();
                    adjust(0);
                    toggle.requestFocus();
                    choose();
                }).show();
            });
        });
    }

    private void adjust(int delta) {
        String id = id();
        if (id.isEmpty() || changing || searching) return;
        changing = true;
        volume.setText("Prüfe …");
        if (!AudioService.running) PairReply.message(this, "Prüfe die gespeicherte Lampe …");
        io.execute(() -> {
            String label = "Keine Antwort";
            String detail;
            String step = "Geräteinfo";
            try {
                Speaker lamp = Speaker.resolve(p.getString("ip", ""), id);
                if (Thread.currentThread().isInterrupted() || !id.equals(id())) throw new InterruptedException();
                p.edit().putString("ip", lamp.ip.getHostAddress()).apply();
                step = "GetVolume";
                int level = delta == 0 ? lamp.volume() : lamp.changeVolume(delta);
                label = "Lautstärke  " + level;
                step = "GetTransportInfo";
                if (delta == 0) lamp.transportState();
                detail = delta == 0 ? "Lampe antwortet · Lautstärke und Wiedergabestatus lesbar" : "Lautstärke geändert";
            } catch (Exception error) { detail = Speaker.explain(error, step); }
            String result = label, report = detail;
            ui.post(() -> {
                changing = false;
                if (isDestroyed() || !id.equals(id())) return;
                volume.setText(result);
                if (!AudioService.running && !awaiting) PairReply.message(this, report);
                render();
            });
        });
    }

    private void choose() {
        boolean paired = p.getBoolean("paired", false);
        new AlertDialog.Builder(this).setTitle("TV-Ton aus allen verfügbaren Apps")
                .setItems(new String[]{paired ? "Lokales ADB verwenden" : "Lokales ADB koppeln",
                        "Standard · Android-Freigabe pro Sitzung"}, (d, index) -> {
                    PairReply.cancel(this);
                    if (index == 0 && !paired) { pairingInfo(); return; }
                    p.edit().putBoolean("local", index == 0).putBoolean("wanted", false).apply();
                    toggle.requestFocus();
                }).show();
    }

    private void pairingInfo() {
        new AlertDialog.Builder(this).setTitle("Diese Box mit Sunus koppeln")
                .setMessage("ADB gibt Sunus weitreichenden Zugriff auf die Box. Nur im eigenen Heimnetz verwenden.\n\n" +
                        "Drahtloses Debugging → Gerät mit Kopplungscode koppeln. Dialog offen lassen. " +
                        "Den Code über die Sunus-Benachrichtigung eingeben. Fehlt diese Funktion, Standard wählen.\n\n" +
                        "Nach dem Einschalten versucht Sunus auch nach einem Neustart automatisch zu verbinden, bis du ausschaltest.")
                .setPositiveButton("Einrichten", (d, w) -> {
                    if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTICE);
                    else beginPairing();
                }).setNegativeButton("Zurück", null).show();
    }

    private void beginPairing() {
        PairReply.begin(this);
        if (!getSystemService(NotificationManager.class).areNotificationsEnabled()) return;
        try { startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); }
        catch (RuntimeException e) { PairReply.message(this, "Entwickleroptionen manuell öffnen oder Standard wählen."); }
    }

    private void unlink() {
        PairReply.cancel(this);
        AudioService.stop(this);
        p.edit().putBoolean("paired", false).putBoolean("local", false).putString("message", "Getrennt.").apply();
        new AlertDialog.Builder(this).setTitle("ADB getrennt")
                .setMessage("Zum Widerruf in den Entwickleroptionen unter „Drahtloses Debugging“ das gekoppelte Gerät „Sunus“ vergessen.").setPositiveButton("OK", null).show();
        toggle.requestFocus();
    }

    private void toggle() {
        if (AudioService.running) { AudioService.stop(this); return; }
        if (searching || awaiting) return;
        if (id().isEmpty()) { search(); return; }
        PairReply.cancel(this);
        if (p.getBoolean("local", false)) { AudioService.start(this, null); return; }
        awaiting = true;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, AUDIO);
        else share();
    }

    private void share() {
        try {
            startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), SHARE);
        } catch (RuntimeException e) {
            awaiting = false;
            PairReply.message(this, "Android bietet keine Wiedergabefreigabe an.");
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        super.onRequestPermissionsResult(code, names, results);
        if (results.length == 0 || results[0] != PackageManager.PERMISSION_GRANTED) {
            awaiting = false;
            PairReply.message(this, "Berechtigung fehlt. Übertragung aus.");
        } else if (code == NOTICE) beginPairing();
        else if (code == AUDIO) share();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SHARE) return;
        awaiting = false;
        if (result == RESULT_OK && data != null) AudioService.start(this, data);
        else PairReply.message(this, "Freigabe abgelehnt. Übertragung aus.");
    }
}
