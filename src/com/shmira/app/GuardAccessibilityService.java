package com.shmira.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Watches the foreground app. Blocks anything not approved, and guards the
 *  Google Play install session: leaving the chosen app's page closes and
 *  locks Play immediately and returns to the kosher store. */
public class GuardAccessibilityService extends AccessibilityService {
    private long lastPlayCheck = 0;
    private String lastBlockedPkg = "";
    private long lastBlockedAt = 0;

    protected void onServiceConnected() {
        super.onServiceConnected();
        // Accessibility came back: restore the full protection layer
        // automatically (service, status, supervisor notification).
        GuardService.restoreProtection(this, "accessibility_on");
    }

    public boolean onUnbind(Intent intent) {
        // Turned off in Settings (that screen is not blocked): alert
        // the supervisor immediately instead of waiting for a poll.
        if (Store.ROLE_PROTECTED.equals(Store.role(this))
                && Store.protectionOn(this))
            GuardService.sendTamperEvent(this, "accessibility_off",
                "הנגישות של שמירה כובתה במכשיר");
        return super.onUnbind(intent);
    }

    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        if (!Store.ROLE_PROTECTED.equals(Store.role(this))) return;
        if (!Store.protectionOn(this)) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;
        String pkg = event.getPackageName().toString();

        if (Catalog.PLAY_STORE_PKG.equals(pkg)) {
            String pending = Store.pendingInstall(this);
            if (pending.length() == 0) {
                // No install session: Play is blocked like any other app.
                if (!Store.canOpen(this, pkg)) block(pkg);
                return;
            }
            guardPlaySession(pending, event);
            return;
        }

        // Settings guard: basic settings are open on every vendor, but
        // sensitive screens (device admin, uninstall,
        // VPN, developer options...) stay blocked while protected.
        if (Store.isBasicSettingsPackage(pkg)
                && Store.tempAllUntil(this) <= System.currentTimeMillis()) {
            String cls = event.getClassName() != null
                ? event.getClassName().toString() : "";
            if (Store.isSensitiveSettingsScreen(cls)) {
                block(pkg);
                return;
            }
        }
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        if (Store.canOpen(this, pkg)) return;
        block(pkg);
    }

    private void block(String pkg) {
        Store.noteBlockedToday(this);
        String label = Store.appLabel(this, pkg);
        long now = System.currentTimeMillis();
        if (!pkg.equals(lastBlockedPkg) || now - lastBlockedAt > 60000) {
            lastBlockedPkg = pkg;
            lastBlockedAt = now;
            Store.log(this, "נחסמה פתיחת: " + label);
            GuardService.sendBlocked(this, pkg, label);
        }
        Intent i = new Intent(this, BlockActivity.class);
        i.putExtra("pkg", pkg);
        i.putExtra("label", label);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
            | Intent.FLAG_ACTIVITY_CLEAR_TOP
            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
    }

    /** During an install session Play may show only the chosen app's page.
     *  If the visible page is anything else (home, search, another app),
     *  close Play, lock it, and go back to the kosher store. */
    private void guardPlaySession(String pendingPkg, AccessibilityEvent event) {
        long now = System.currentTimeMillis();
        // Give the details page a few seconds to load before judging.
        if (now - Store.pendingInstallStart(this) < 5000) return;
        if (now - lastPlayCheck < 700) return;
        lastPlayCheck = now;

        String className = event.getClassName() != null
            ? event.getClassName().toString().toLowerCase() : "";
        if (className.contains("search")) {
            closePlay(pendingPkg);
            return;
        }

        AccessibilityNodeInfo rootNode = null;
        try { rootNode = getRootInActiveWindow(); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        if (rootNode == null) return;
        List<String> texts = new ArrayList<String>();
        collectTexts(rootNode, texts, 0);
        if (texts.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (String t : texts) sb.append(t).append('\n');
        String page = sb.toString();

        for (String alias : Catalog.aliases(pendingPkg)) {
            if (alias.length() > 1 && page.contains(alias)) return; // still on the right page
        }
        // Download in progress for the chosen app may hide its name briefly.
        if (page.contains("%") && (page.contains("ביטול") || page.contains("Cancel"))) return;

        closePlay(pendingPkg);
    }

    private void collectTexts(AccessibilityNodeInfo node, List<String> out, int depth) {
        if (node == null || depth > 14 || out.size() > 350) return;
        CharSequence t = node.getText();
        if (t != null && t.length() > 0) out.add(t.toString());
        CharSequence d = node.getContentDescription();
        if (d != null && d.length() > 0) out.add(d.toString());
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = null;
            try { child = node.getChild(i); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            if (child != null) collectTexts(child, out, depth + 1);
        }
    }

    private void closePlay(String pendingPkg) {
        Store.clearPendingInstall(this);
        Store.setTempApp(this, Catalog.PLAY_STORE_PKG, 0);
        String label = Store.appLabel(this, pendingPkg);
        Store.log(this, "יציאה מעמוד ההתקנה של " + label + " — Google Play נסגר וננעל");
        try {
            JSONObject o = Net.base(this, "play_closed");
            o.put("pkg", pendingPkg);
            o.put("label", label);
            o.put("device", Store.deviceName(this));
            Net.publish(this, o);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        Toast.makeText(this, "יצאת מעמוד ההתקנה — Google Play נסגר וננעל",
            Toast.LENGTH_LONG).show();
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
            | Intent.FLAG_ACTIVITY_CLEAR_TOP
            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        Store.broadcast(this);
    }

    public void onInterrupt() {}
}
