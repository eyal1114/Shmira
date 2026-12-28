package com.shmira.app;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

public class AdminReceiver extends DeviceAdminReceiver {
    public void onEnabled(Context context, Intent intent) {
        Store.log(context, "הגנת ההסרה הופעלה (מנהל מכשיר)");
        Toast.makeText(context, "שמירה: הגנת ההסרה פעילה", Toast.LENGTH_SHORT).show();
    }

    public void onDisabled(Context context, Intent intent) {
        Store.log(context, "הגנת ההסרה כובתה");
    }

    public CharSequence onDisableRequested(Context context, Intent intent) {
        return "כיבוי ההגנה יאפשר להסיר את שמירה מהמכשיר. אם המפקח קבע קוד ניהול, יש לקבל ממנו אישור קודם.";
    }
}
