package de.kugelblytz.sunustv;

import android.content.*;

public final class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        SharedPreferences p = AudioService.prefs(context);
        if (Policy.resume(p.getBoolean("wanted", false), p.getBoolean("local", false),
                p.getBoolean("paired", false), p.getString("id", ""))) {
            AudioService.start(context, null);
        }
    }
}
