package com.shmira.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/** Watches installs: closes the Play Store session after a catalog install,
 *  and alerts the guardian about any non-catalog install (which stays blocked). */
public class PackageReceiver extends BroadcastReceiver {
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getData() == null) return;
        if (!Store.ROLE_PROTECTED.equals(Store.role(context))) return;
        String pkg = intent.getData().getSchemeSpecificPart();
        if (pkg == null || pkg.equals(context.getPackageName())) return;
        boolean replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false);
        if (replacing) return;

        String label = Store.appLabel(context, pkg);
        String pending = Store.pendingInstall(context);
        if (pkg.equals(pending)) {
            Store.clearPendingInstall(context);
            Store.setTempApp(context, Catalog.PLAY_STORE_PKG, 0);
            Store.setAppAllowed(context, pkg, true);
            Store.log(context, "הותקנה מהחנות הכשרה: " + label + " — Google Play נסגר שוב");
            send(context, "installed_ok", pkg, label);
            GuardService.sendStatus(context);
            new Thread(new Runnable() {
                public void run() { GuardService.sendApps(context); }
            }).start();
        } else if (!Catalog.contains(pkg) && !Store.isAllowed(context, pkg)) {
            Store.log(context, "הותקנה אפליקציה מחוץ לחנות הכשרה והיא חסומה: " + label);
            send(context, "installed_blocked", pkg, label);
        } else {
            Store.log(context, "הותקנה: " + label);
            send(context, "installed_ok", pkg, label);
        }
        final Context fc = context;
        new Thread(new Runnable() {
            public void run() { GuardService.sendApps(fc); }
        }).start();
        Store.broadcast(context);
    }

    private void send(Context c, String type, String pkg, String label) {
        try {
            JSONObject o = Net.base(c, type);
            o.put("pkg", pkg);
            o.put("label", label);
            o.put("device", Store.deviceName(c));
            Net.publish(c, o);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }
}
