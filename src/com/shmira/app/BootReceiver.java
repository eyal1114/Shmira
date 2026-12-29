package com.shmira.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    public void onReceive(Context context, Intent intent) {
        if (Store.code(context).length() == 0) return;
        boolean shouldRun =
            (Store.ROLE_PROTECTED.equals(Store.role(context)) && Store.protectionOn(context))
            || (Store.ROLE_GUARDIAN.equals(Store.role(context)) && Store.guardianConnected(context));
        if (shouldRun) {
            try { GuardService.start(context); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        }
    }
}
