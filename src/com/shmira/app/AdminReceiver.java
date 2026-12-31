package com.shmira.app;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** Removal-protection layer (regular device admin, no reset / no
 *  Device Owner). While active, Android refuses to uninstall Shmira.
 *  The system disable screen is not blocked; instead the supervisor
 *  is alerted the moment disabling is requested and again if it is
 *  actually turned off, unless the supervisor authorized removal
 *  with the management PIN or a remote command. */
public class AdminReceiver extends DeviceAdminReceiver {
    public void onEnabled(Context context, Intent intent) {
        Store.log(context, "הגנת ההסרה הופעלה (מנהל מכשיר)");
        Toast.makeText(context, "שמירה: הגנת ההסרה פעילה", Toast.LENGTH_SHORT).show();
        GuardService.noteAdminState(context, true);
        GuardService.restoreProtection(context, "admin_on");
    }

    public void onDisabled(Context context, Intent intent) {
        boolean authorized = Store.adminRemovalAuthorized(context);
        Store.clearAdminRemovalAuthorization(context);
        Store.log(context, authorized
            ? "הגנת ההסרה כובתה באישור מפקח"
            : "⚠ הגנת ההסרה כובתה בלי אישור מפקח");
        if (!authorized)
            GuardService.sendTamperEvent(context, "admin_off",
                "הגנת ההסרה כובתה — עכשיו אפשר להסיר את שמירה");
        GuardService.noteAdminState(context, false);
        GuardService.sendStatus(context);
    }

    public CharSequence onDisableRequested(Context context, Intent intent) {
        if (!Store.adminRemovalAuthorized(context)) {
            Store.log(context, "⚠ ניסיון לכבות את הגנת ההסרה");
            GuardService.sendTamperEvent(context, "admin_disable_requested",
                "ניסיון לכבות את הגנת ההסרה של שמירה");
            return "כיבוי ההגנה יאפשר להסיר את שמירה מהמכשיר. "
                + "המפקח קיבל התראה על הניסיון. "
                + "להסרה מאושרת יש להשתמש בקוד הניהול של המפקח בתוך שמירה.";
        }
        return "הסרת הגנת ההסרה אושרה על ידי המפקח.";
    }
}
