package com.shmira.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    static final String VERSION = "4.28";
    // theme (light per spec, dark optional)
    private int BG, CARD, INK, MUTED, PRIMARY, SUCCESS, WARN, DANGER, INPUT_BG, BORDER;
    private Typeface fontRegular, fontBold;
    private String currentTab = "status";
    private String storeView = "all";
    private Catalog.Item editItem = null;
    private int calOffset = 0;
    private String deviceAppsView = "open";
    private boolean allRequests = false;
    private String focusReqId = "";
    private boolean deviceDetail = false;
    private boolean showDevices = false;
    private String entryRole = "";       // chosen on entry screen, before registration
    private String accountMode = "login"; // login | create | join
    private boolean forceEntry = false;
    private String pendingGoogleRole = "";
    private static final int RC_GOOGLE = 7001;

    private Button googleButton(final String role) {
        Button b = button("התחבר עם Google — בלי סיסמה חדשה", true);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pendingGoogleRole = role;
                try {
                GoogleSignInOptions opts = new GoogleSignInOptions.Builder(
                        GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(Fb.WEB_CLIENT_ID)
                    .requestEmail()
                    .build();
                GoogleSignInClient client = GoogleSignIn.getClient(MainActivity.this, opts);
                client.signOut();
                startActivityForResult(client.getSignInIntent(), RC_GOOGLE);
                } catch (Throwable t) {
                    showErrorDialog("שגיאת Google", t);
                }
            }
        });
        return b;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != RC_GOOGLE) return;
        try { handleGoogleResult(data); } catch (Throwable t) {
            showErrorDialog("שגיאת Google", t);
        }
    }

    private void showErrorDialog(String title, Throwable t) {
        java.io.StringWriter sw = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(sw));
        final String full = sw.toString();
        boolean isMain = Invite.MAIN_EMAIL.equalsIgnoreCase(Fb.email(this));
        TextView tv = new TextView(this);
        tv.setText(isMain ? full
            : "משהו השתבש. נסה שוב, ואם זה חוזר — שלח את השגיאה למפקח.");
        tv.setTextSize(12);
        tv.setTextIsSelectable(true);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad, pad, pad);
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this).setTitle(title).setView(sv)
                .setPositiveButton("העתק שגיאה", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                getSystemService(CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("error", full));
                        toast("השגיאה הועתקה — הדבק לי אותה בצ׳אט");
                    }
                })
                .setNegativeButton("סגור", null).show();
    }

    private void askInviteCode(final String email) {
        final EditText input = new EditText(this);
        input.setHint("קוד חיבור מהמפקח הראשי");
        input.setGravity(android.view.Gravity.CENTER);
        new AlertDialog.Builder(this)
                .setTitle("נדרש קוד חיבור")
                .setMessage("החשבון " + email + " עדיין לא הופעל. הזן את הקוד שקיבלת מהמפקח הראשי.")
                .setView(input)
                .setPositiveButton("הפעל", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        final String code = input.getText().toString().trim();
                        if (code.length() < 6) { toast("קוד קצר מדי"); return; }
                        showLoading("בודק קוד…");
                        Invite.verify(MainActivity.this, code, new Invite.Callback() {
                            public void done(final boolean ok, final JSONObject invite,
                                             final String message) {
                                runOnUiThread(new Runnable() {
                                    public void run() {
                                        hideLoading();
                                        if (!ok) { toast(message); askInviteCode(email); return; }
                                        String kind = invite.optString("kind");
                                        String expected = Store.ROLE_GUARDIAN.equals(pendingGoogleRole)
                                                ? "supervisor" : "user";
                                        if (pendingGoogleRole.length() > 0
                                                && !expected.equals(kind)) {
                                            toast("supervisor".equals(kind)
                                                ? "זה קוד מפקח, לא קוד משתמש מפוקח"
                                                : "זה קוד משתמש, לא קוד מפקח");
                                            askInviteCode(email); return;
                                        }
                                        Invite.setActivated(MainActivity.this, kind,
                                                invite.optString("main"));
                                        Invite.setSubscription(MainActivity.this,
                                                invite.optInt("days", 0));
                                        Invite.redeem(MainActivity.this, code, invite);
                                        boolean supervisor = "supervisor".equals(kind);
                                        pendingGoogleRole = supervisor
                                                ? Store.ROLE_GUARDIAN : Store.ROLE_PROTECTED;
                                        if (supervisor) {
                                            JSONArray devs = invite.optJSONArray("devices");
                                            if (devs != null) {
                                                for (int i = 0; i < devs.length(); i++) {
                                                    String dc = devs.optString(i);
                                                    if (dc.length() > 0)
                                                        Store.addDevice(MainActivity.this, dc, "");
                                                }
                                            }
                                        }
                                        forceEntry = false;
                                        Store.setRole(MainActivity.this, pendingGoogleRole);
                                        if (supervisor) {
                                            Store.setGuardianConnected(MainActivity.this, true);
                                            toast("הופעלת כמפקח תחת המפקח הראשי ✓");
                                        } else {
                                            if (Store.code(MainActivity.this).length() == 0)
                                                Store.setCode(MainActivity.this, Store.newCode());
                                            Invite.claimSession(MainActivity.this);
                                            toast("החשבון הופעל ✓");
                                        }
                                        GuardService.start(MainActivity.this);
                                        GuardService.announce(MainActivity.this);
                                        if (!supervisor) Invite.publishRegistration(MainActivity.this);
                                        buildUi();
                                    }
                                });
                            }
                        });
                    }
                })
                .setNegativeButton("ביטול", null)
                .show();
    }

    private void handleGoogleResult(Intent data) {
        Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(data);
        try {
            GoogleSignInAccount account = task.getResult(ApiException.class);
            if (account == null || account.getIdToken() == null) {
                toast("התחברות Google נכשלה"); return;
            }
            toast("מתחבר עם Google…");
            Fb.signInWithGoogle(this, account.getIdToken(), new Fb.Callback() {
                public void done(final boolean ok, final String message) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!ok) { toast(message); return; }
                            String email = Fb.email(MainActivity.this);
                            String name = Fb.displayName(MainActivity.this);
                            if (name.length() > 0 && Store.myName(MainActivity.this).length() == 0) {
                                Store.setRegistration(MainActivity.this, name,
                                    Store.myPhone(MainActivity.this));
                            }
                            boolean isMainEmail = Invite.MAIN_EMAIL.equalsIgnoreCase(email);
                            if (!isMainEmail && pendingInvite != null) {
                                String kind = pendingInvite.optString("kind");
                                Invite.setActivated(MainActivity.this, kind,
                                        pendingInvite.optString("main"));
                                Invite.setSubscription(MainActivity.this,
                                        pendingInvite.optInt("days", 0));
                                if ("supervisor".equals(kind)) {
                                    JSONArray devs = pendingInvite.optJSONArray("devices");
                                    if (devs != null) {
                                        for (int i = 0; i < devs.length(); i++) {
                                            String dc = devs.optString(i);
                                            if (dc.length() > 0)
                                                Store.addDevice(MainActivity.this, dc, "");
                                        }
                                    }
                                }
                                Invite.redeem(MainActivity.this, pendingInviteCode,
                                        pendingInvite);
                                pendingInvite = null; pendingInviteCode = "";
                            }
                            if (!isMainEmail && !Invite.isActivated(MainActivity.this)) {
                                askInviteCode(email);
                                return;
                            }
                            boolean guardian = Store.ROLE_GUARDIAN.equals(pendingGoogleRole);
                            forceEntry = false;
                            Store.setRole(MainActivity.this, pendingGoogleRole);
                            if (guardian) {
                                Store.setGuardianConnected(MainActivity.this, true);
                            } else {
                                if (Store.code(MainActivity.this).length() == 0) {
                                    Store.setCode(MainActivity.this, Store.newCode());
                                }
                                Invite.claimSession(MainActivity.this);
                            }
                            GuardService.start(MainActivity.this);
                            GuardService.announce(MainActivity.this);
                            if (!guardian) Invite.publishRegistration(MainActivity.this);
                            toast("מחובר עם Google: " + email);
                            buildUi();
                        }
                    });
                }
            });
        } catch (ApiException e) {
            toast("התחברות Google בוטלה או נכשלה (" + e.getStatusCode() + ")");
        }
    }
    private static long lastAnnounce = 0;   // user asked to switch side from account screen

    private LinearLayout root;
    private View rootFrame;
    private final Map<String, String> savedInputs = new HashMap<String, String>();
    private BroadcastReceiver receiver;

    private interface PinCallback { void run(); }

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                getSharedPreferences("shmira_crash", MODE_PRIVATE).edit()
                        .putString("last", sw.toString()).commit();
            } catch (Throwable ignored) {}
            if (prev != null) prev.uncaughtException(t, e);
            }
        });
        String crash = getSharedPreferences("shmira_crash", MODE_PRIVATE).getString("last", null);
        if (crash != null) {
            getSharedPreferences("shmira_crash", MODE_PRIVATE).edit().remove("last").apply();
            final String msg = crash.length() > 1500 ? crash.substring(0, 1500) : crash;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() {
                    new AlertDialog.Builder(MainActivity.this).setTitle("קריסה קודמת")
                            .setMessage(msg).setPositiveButton("הבנתי", null).show();
                }
            }, 800);
        }
        try {
            fontRegular = Typeface.createFromAsset(getAssets(), "fonts/heebo_regular.ttf");
            fontBold = Typeface.createFromAsset(getAssets(), "fonts/heebo_bold.ttf");
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        Store.ensureDefaults(this);
        Store.migrateDevices(this);
        // Legacy Account/MQTT credentials are gone: wipe any leftovers.
        getSharedPreferences("shmira", MODE_PRIVATE).edit().remove("acc_user").remove("acc_pass")
            .remove("acc_pending").apply();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
        receiver = new BroadcastReceiver() {
            public void onReceive(Context context, Intent intent) {
                String sig = uiSignature();
                if (sig.equals(lastSignature)) return;
                lastSignature = sig;
                // No periodic refresh: rebuild only on real data change,
                // and never while the user is touching/scrolling.
                if (System.currentTimeMillis() - lastTouchAt < 2500) {
                    lastSignature = "";
                    return;
                }
                buildUi();
            }
        };
        IntentFilter filter = new IntentFilter(Store.ACTION_UPDATE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver, filter);
        if (Store.role(this).length() > 0) {
            try { GuardService.start(this); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            GuardService.pollFirestoreNow();
            Net.fetchGlobalConfig(this);
            if (Store.ROLE_GUARDIAN.equals(Store.role(this))) {
                Invite.fetchRegistrations(this, new Invite.Callback() {
                    public void done(boolean ok, JSONObject invite, String message) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                GuardService.start(MainActivity.this);
                                buildUi();
                            }
                        });
                    }
                });
            } else if (Store.ROLE_PROTECTED.equals(Store.role(this))) {
                Invite.publishRegistration(this);
                if (Invite.expired(this)) showRenewDialog();
            }
            if (Store.ROLE_PROTECTED.equals(Store.role(this))
                    && Store.code(this).length() > 0) {
                GuardService.announce(this);
            }
        }
        handleRequestIntent(getIntent());
        buildUi();
    }

    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (handleRequestIntent(intent)) buildUi();
    }

    // Notification tap: open the specific approval request, not the home screen.
    private boolean handleRequestIntent(Intent intent) {
        if (intent == null) return false;
        String reqId = intent.getStringExtra("open_request_id");
        if (reqId == null || reqId.length() == 0) return false;
        intent.removeExtra("open_request_id");
        if (!Store.ROLE_GUARDIAN.equals(Store.role(this))) return false;
        focusReqId = reqId;
        allRequests = true;
        deviceDetail = false;
        currentTab = "requests";
        boolean found = false;
        JSONArray reqs = Store.requests(this);
        for (int i = 0; i < reqs.length(); i++) {
            JSONObject r = reqs.optJSONObject(i);
            if (r != null && reqId.equals(r.optString("id"))) { found = true; break; }
        }
        if (!found) toast("הבקשה מההתראה כבר טופלה או לא נמצאה");
        return true;
    }

    protected void onDestroy() {
        try { unregisterReceiver(receiver); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        super.onDestroy();
    }

    protected void onResume() {
        super.onResume();
        // Automatic restore whenever Shmira is opened again.
        GuardService.restoreProtection(this, "app_open");
        buildUi();
    }

    private void applyTheme() {
        if (Store.darkMode(this)) {
            BG = Color.parseColor("#0F172A"); CARD = Color.parseColor("#1E293B");
            INK = Color.WHITE; MUTED = Color.parseColor("#94A3B8");
            INPUT_BG = Color.parseColor("#0B1220"); BORDER = Color.parseColor("#334155");
        } else {
            BG = Color.parseColor("#F8FAFC"); CARD = Color.WHITE;
            INK = Color.parseColor("#0F172A"); MUTED = Color.parseColor("#475569");
            INPUT_BG = Color.parseColor("#EEF2F7"); BORDER = Color.parseColor("#E2E8F0");
        }
        boolean dark = Store.darkMode(this);
        PRIMARY = Color.parseColor(dark ? "#93C5FD" : Registry.DESIGN_PRIMARY);
        SUCCESS = Color.parseColor(dark ? "#34D399" : Registry.DESIGN_SUCCESS);
        try {
            org.json.JSONObject cfg = Store.config(this);
            if (cfg.optString("primary").length() > 0)
                PRIMARY = Color.parseColor(cfg.optString("primary"));
            if (cfg.optString("success").length() > 0)
                SUCCESS = Color.parseColor(cfg.optString("success"));
            if (!Store.darkMode(this)) {
                if (cfg.optString("bg").length() > 0)
                    BG = Color.parseColor(cfg.optString("bg"));
                if (cfg.optString("card").length() > 0)
                    CARD = Color.parseColor(cfg.optString("card"));
                if (cfg.optString("ink").length() > 0)
                    INK = Color.parseColor(cfg.optString("ink"));
            }
            if (cfg.has("dark")) {
                // editor dark toggle is applied via Store in config handler below
            }
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        WARN = Color.parseColor(dark ? "#FBBF24" : "#B45309");
        DANGER = Color.parseColor(dark ? "#F87171" : "#B91C1C");
        try {
            getWindow().setStatusBarColor(BG);
            getWindow().setNavigationBarColor(CARD);
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (Store.darkMode(this)) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    // ---------------- UI helpers ----------------
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    /** Brand logo (new icon) as an ImageView, size in dp. */
    private ImageView logoView(int sizeDp) {
        ImageView iv = new ImageView(this);
        int id = getResources().getIdentifier("shmira_logo", "drawable", getPackageName());
        if (id != 0) iv.setImageResource(id);
        iv.setContentDescription("שמירה");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        lp.setMargins(0, 0, dp(8), 0);
        iv.setLayoutParams(lp);
        return iv;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        int r = Store.config(this).optInt("radius", -1);
        d.setCornerRadius(dp(r >= 0 ? r : radius));
        return d;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        double scale = Store.config(this).optDouble("font_scale", 1.0);
        t.setTextSize((float) (size * scale));
        t.setTextColor(color);
        if (bold && fontBold != null) t.setTypeface(fontBold);
        else if (fontRegular != null) t.setTypeface(fontRegular);
        t.setLineSpacing(0, 1.15f);
        t.setGravity(Gravity.RIGHT);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = rounded(CARD, 22);
        bg.setStroke(dp(1), Store.darkMode(this) ? 0xFF1E4A7A : BORDER);
        c.setBackground(bg);
        c.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        c.setLayoutParams(lp);
        return c;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.WHITE : INK);
        if (fontBold != null) b.setTypeface(fontBold);
        if (primary) {
            GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF0369A1, 0xFF1D4ED8});
            g.setCornerRadius(dp(18));
            b.setBackground(g);
        } else b.setBackground(rounded(INPUT_BG, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(7);
        b.setLayoutParams(lp);
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        b.setMinHeight(dp(48));
        b.setMinWidth(dp(48));
        b.setContentDescription(label);
        return b;
    }

    private EditText input(String hint, String tag, String value, boolean numeric) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(INK);
        if (fontRegular != null) e.setTypeface(fontRegular);
        e.setTextSize(17);
        e.setTag(tag);
        e.setBackground(rounded(INPUT_BG, 10));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setMinHeight(dp(48));
        e.setContentDescription(hint);
        if (numeric) e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        String saved = savedInputs.get(tag);
        e.setText(saved != null ? saved : (value == null ? "" : value));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        e.setLayoutParams(lp);
        return e;
    }

    private String inputValue(String tag) {
        View base = rootFrame != null ? rootFrame : root;
        if (base == null) return "";
        View v = base.findViewWithTag(tag);
        if (v instanceof EditText) return ((EditText) v).getText().toString().trim();
        String s = savedInputs.get(tag);
        return s == null ? "" : s;
    }

    private void collectInputs(View v) {
        if (v instanceof EditText && v.getTag() != null) {
            savedInputs.put(String.valueOf(v.getTag()), ((EditText) v).getText().toString());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectInputs(g.getChildAt(i));
        }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private void requirePin(final PinCallback cb) {
        if (!Store.hasPin(this)) { cb.run(); return; }
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("קוד ניהול של המפקח");
        new AlertDialog.Builder(this)
            .setTitle("נדרש אישור מפקח")
            .setMessage("הזן את קוד הניהול שהמפקח קבע")
            .setView(e)
            .setPositiveButton("אישור", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (Store.pinOk(MainActivity.this, e.getText().toString())) cb.run();
                    else toast("קוד שגוי");
                }
            })
            .setNegativeButton("ביטול", null)
            .show();
    }

    // ---------------- main build ----------------
    private android.app.ProgressDialog loadingDialog;
    private void showLoading(String msg) {
        hideLoading();
        loadingDialog = new android.app.ProgressDialog(this);
        loadingDialog.setMessage(msg);
        loadingDialog.setCancelable(true);
        loadingDialog.show();
    }
    private void hideLoading() {
        if (loadingDialog != null) { try { loadingDialog.dismiss(); } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); } loadingDialog = null; }
    }

    private void buildUi() {
        lastBuildAt = System.currentTimeMillis();
        hideLoading();
        applyTheme();
        if (rootFrame != null) collectInputs(rootFrame);
        else if (root != null) collectInputs(root);
        String role = Store.role(this);
        if (forceEntry && Store.ROLE_PROTECTED.equals(entryRole)) {
            showEntry(protectedAccountCard());
            return;
        }
        if (forceEntry && Store.ROLE_GUARDIAN.equals(entryRole)) {
            showEntry(accountCard());
            return;
        }
        if (role.length() == 0 && entryRole.length() == 0) {
            showEntry(buildRoleChoiceCard());
            return;
        }
        if (role.length() == 0 && Store.ROLE_PROTECTED.equals(entryRole)) {
            showEntry(protectedAccountCard());
            return;
        }
        if ((role.length() == 0 && Store.ROLE_GUARDIAN.equals(entryRole))
                || (Store.ROLE_GUARDIAN.equals(role) && Fb.email(this).length() == 0)) {
            showEntry(accountCard());
            return;
        }
        if (Store.ROLE_PROTECTED.equals(role) && Fb.email(this).length() == 0) {
            showEntry(protectedAccountCard());
            return;
        }
        buildShell(role);
    }

    /** App shell: header, tab content, bottom navigation (per spec). */
    private long lastTouchAt = 0;
    private long lastBuildAt = 0;
    private boolean rebuildScheduled = false;
    private String lastSignature = "";
    private String uiSignature() {
        try {
            String dev = Store.devices(this).toString()
                .replaceAll("\"last\":\\d+", "").replaceAll("\"seen\":\\d+", "");
            return dev + Store.requests(this).toString()
                + Store.protectionOn(this) + Store.accessibilityOn(this)
                + Store.deviceAdminOn(this)
                + Store.tempAllUntil(this) + Store.configText(this, "ota_version", "");
        } catch (Exception e) { return ""; }
    }
    private int savedScrollY = 0;
    private String savedScrollKey = "";
    private ScrollView currentScroll;

    private long lastPullAt = 0;
    private TextView pullIndicator;
    private void pullRefresh() {
        if (System.currentTimeMillis() - lastPullAt < 3000) return;
        lastPullAt = System.currentTimeMillis();
        toast("🔄 מרענן…");
        GuardService.pollFirestoreNow();
        Net.fetchGlobalConfig(this);
        String role = Store.role(this);
        if (Store.ROLE_GUARDIAN.equals(role)) {
            Invite.fetchRegistrations(this, new Invite.Callback() {
                public void done(boolean ok, JSONObject invite, String message) {
                    runOnUiThread(new Runnable() {
                        public void run() { buildUi(); }
                    });
                }
            });
            try {
                org.json.JSONArray devs = Store.devices(this);
                for (int i = 0; i < devs.length(); i++) {
                    String code = devs.getJSONObject(i).optString("code");
                    if (code.length() > 0) {
                        JSONObject ping = new JSONObject();
                        ping.put("type", "ping");
                        Net.publishTo(this, code, ping);
                    }
                }
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        } else if (Store.ROLE_PROTECTED.equals(role)) {
            Invite.publishRegistration(this);
            try { GuardService.start(this); } catch (Exception ignored) {}
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            public void run() { buildUi(); }
        }, 1500);
    }

    private void buildShell(String role) {
        String scrollKey = role + "|" + currentTab + "|" + deviceDetail;
        if (!scrollKey.equals(savedScrollKey)) {
            savedScrollY = 0;
        }
        savedScrollKey = scrollKey;
        boolean prot = Store.ROLE_PROTECTED.equals(role);
        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackgroundColor(BG);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(10), dp(16), dp(2));
        header.addView(logoView(36));
        TextView title = text(Store.configText(this, "app_name", "שמירה") + " " + VERSION, 22, PRIMARY, true);
        title.setSingleLine(true);
        header.addView(title);
        TextView sub = text(prot ? "  •  טלפון מוגן"
            : "  •  מפקח" + (deviceDetail
                ? "  •  " + Store.deviceDisplayName(this, Store.activeCode(this)) : ""),
            13, MUTED, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(sub, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView themeBtn = text(Store.darkMode(this) ? "☀️" : "🌙", 22, INK, true);
        themeBtn.setContentDescription(Store.darkMode(this)
                ? "מעבר למצב בהיר" : "מעבר למצב כהה");
        themeBtn.setMinWidth(dp(48));
        themeBtn.setMinHeight(dp(48));
        themeBtn.setGravity(Gravity.CENTER);
        themeBtn.setFocusable(true);
        themeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Store.setDarkMode(MainActivity.this, !Store.darkMode(MainActivity.this));
                buildUi();
            }
        });
        header.addView(themeBtn);
        frame.addView(header);
        pullIndicator = text("🔄", 22, PRIMARY, true);
        pullIndicator.setGravity(Gravity.CENTER);
        pullIndicator.setVisibility(View.GONE);
        frame.addView(pullIndicator, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0));

        ScrollView scroll = new ScrollView(this);
        scroll.getViewTreeObserver().addOnScrollChangedListener(
            new android.view.ViewTreeObserver.OnScrollChangedListener() {
                public void onScrollChanged() {
                    if (currentScroll == scroll) savedScrollY = scroll.getScrollY();
                }
            });
        scroll.setOnTouchListener(new View.OnTouchListener() {
            private float downY = -1;
            private boolean pulled = false;
            public boolean onTouch(View v, android.view.MotionEvent e) {
                lastTouchAt = System.currentTimeMillis();
                if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    downY = e.getY(); pulled = false;
                } else if (e.getAction() == android.view.MotionEvent.ACTION_MOVE
                        && downY >= 0 && !pulled
                        && ((ScrollView) v).getScrollY() == 0) {
                    if (!"status".equals(currentTab)) return false;
                    float dy = e.getY() - downY;
                    if (dy > dp(12) && pullIndicator != null) {
                        pullIndicator.setVisibility(View.VISIBLE);
                        LinearLayout.LayoutParams lp =
                            (LinearLayout.LayoutParams) pullIndicator.getLayoutParams();
                        lp.height = (int) Math.min(dy / 2, dp(56));
                        pullIndicator.setLayoutParams(lp);
                        pullIndicator.setRotation(dy * 2.2f);
                        pullIndicator.setAlpha(Math.min(1f, dy / dp(110)));
                    }
                    if (dy > dp(110)) {
                        pulled = true;
                        if (pullIndicator != null) {
                            pullIndicator.setText("🔄");
                            pullIndicator.setRotation(0);
                            android.view.animation.RotateAnimation spin =
                                new android.view.animation.RotateAnimation(0, 360,
                                    android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f,
                                    android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f);
                            spin.setDuration(700);
                            spin.setRepeatCount(2);
                            pullIndicator.startAnimation(spin);
                        }
                        pullRefresh();
                    }
                } else if (e.getAction() == android.view.MotionEvent.ACTION_UP
                        || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                    downY = -1;
                    if (!pulled && pullIndicator != null) {
                        pullIndicator.setVisibility(View.GONE);
                        LinearLayout.LayoutParams lp =
                            (LinearLayout.LayoutParams) pullIndicator.getLayoutParams();
                        lp.height = 0;
                        pullIndicator.setLayoutParams(lp);
                    }
                }
                return false;
            }
        });
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (prot && "browser".equals(currentTab)) content.setPadding(0, 0, 0, 0);
        else if ("store".equals(currentTab) || "lists".equals(currentTab))
            content.setPadding(dp(8), dp(2), dp(8), dp(16));
        else content.setPadding(dp(14), dp(2), dp(14), dp(16));
        boolean browserTab = prot && "browser".equals(currentTab);
        if (browserTab) {
            // Browser gets the full remaining height directly: no nested
            // ScrollView, toolbar always reachable at the bottom.
            content.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            frame.addView(content);
        } else {
            scroll.addView(content);
            frame.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        root = content;

        if (prot) {
            if ("pages".equals(currentTab)) buildCustomPages(content);
            else if ("store".equals(currentTab)) buildStore(content);
            else if ("browser".equals(currentTab)) buildBrowser(content);
            else if ("requests".equals(currentTab)) buildMyRequests(content);
            else if ("settings".equals(currentTab)) buildProtectedSettings(content);
            else buildProtectedStatus(content);
        } else if (!deviceDetail) {
            if ("notifications".equals(currentTab)) buildNotifications(content);
            else if ("lists".equals(currentTab)) buildGuardianStore(content);
            else if ("settings".equals(currentTab)) buildGeneralSettings(content);
            else if ("supervisors".equals(currentTab)) buildSupervisors(content);
            else if ("devices".equals(currentTab)) buildDeviceCategories(content);
            else if ("requests".equals(currentTab) && allRequests) buildRequests(content);
            else if ("supervised".equals(currentTab)) { showDevices = true; buildGuardianStatus(content); }
            else { showDevices = false; buildGuardianStatus(content); }
        } else {
            if ("requests".equals(currentTab)) buildRequests(content);
            else if ("actions".equals(currentTab)) buildGuardianActions(content);
            else if ("apps".equals(currentTab)) buildGuardianApps(content);
            else if ("settings".equals(currentTab)) buildGuardianSettings(content);
            else buildGuardianStatus(content);
        }

        if (prot || !deviceDetail) frame.addView(bottomNav(prot));
        frame.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v,
                    android.view.WindowInsets insets) {
                v.setPadding(insets.getSystemWindowInsetLeft(),
                    insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),
                    insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        rootFrame = frame;
        currentScroll = browserTab ? null : scroll;
        setContentView(frame);
        frame.requestApplyInsets();
        if (!browserTab && savedScrollY > 0) {
            final int y = savedScrollY;
            scroll.post(new Runnable() {
                public void run() { scroll.scrollTo(0, y); }
            });
            scroll.postDelayed(new Runnable() {
                public void run() { scroll.scrollTo(0, y); }
            }, 120);
        }
    }

    private View bottomNav(boolean prot) {
        boolean hasPages = Store.config(this).optJSONArray("pages") != null
            && Store.config(this).optJSONArray("pages").length() > 0;
        String[][] tabs = prot
            ? (hasPages
                ? new String[][]{{"status","🛡","סטטוס"},{"store","🏪","חנות"},
                                 {"browser","🌐","דפדפן"},{"requests","✉️","בקשות"},
                                 {"settings","⚙️","הגדרות"}}
                : new String[][]{{"status","🛡","סטטוס"},{"store","🏪","חנות"},
                                 {"browser","🌐","דפדפן"},{"requests","✉️","בקשות"},
                                 {"settings","⚙️","הגדרות"}})
            : deviceDetail
                ? new String[][]{{"status","📱","מכשיר"},{"requests","✉️","בקשות"},
                                 {"apps","📱","אפליקציות"},{"settings","⚙️","הגדרות"}}
                : new String[][]{{"status","🏠","דף הבית"},{"devices","📱","מכשירים"},{"lists","🏪","חנות"},{"notifications","🔔","התראות"},{"settings","⚙️","הגדרות"}};
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        nav.setBackgroundColor(CARD);
        nav.setPadding(dp(6), dp(6), dp(6), dp(10));
        for (final String[] tab : tabs) {
            boolean selected = tab[0].equals(currentTab)
                || ("status".equals(tab[0]) && !isKnownTab(prot));
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(4), dp(6), dp(4), dp(4));
            item.setMinimumHeight(dp(48));
            item.setContentDescription(tab[2]);
            item.setFocusable(true);
            if (selected) item.setBackground(rounded(INPUT_BG, 12));
            String label = tab[2];
            if (!prot && deviceDetail && "requests".equals(tab[0])) {
                int n = 0;
                JSONArray all = Store.requests(this);
                for (int j = 0; j < all.length(); j++) {
                    if (Store.activeCode(this).equals(all.optJSONObject(j).optString("code"))) n++;
                }
                if (n > 0) label = label + " (" + n + ")";
            }
            TextView icon = text(tab[1], 21, selected ? PRIMARY : MUTED, false);
            icon.setGravity(Gravity.CENTER);
            item.addView(icon);
            TextView name = text(label, 13, selected ? PRIMARY : MUTED, selected);
            name.setGravity(Gravity.CENTER);
            item.addView(name);
            item.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    currentTab = tab[0];
                    buildUi();
                }
            });
            nav.addView(item, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return nav;
    }

    private boolean isKnownTab(boolean prot) {
        if ("status".equals(currentTab) || "devices".equals(currentTab) || "requests".equals(currentTab)
                || "pages".equals(currentTab)
                || "notifications".equals(currentTab) || "lists".equals(currentTab)
                || "settings".equals(currentTab) || "browser".equals(currentTab)) return true;
        return prot ? "store".equals(currentTab) : "apps".equals(currentTab);
    }

    public void onBackPressed() {
        if ("browser".equals(currentTab) && keptWeb != null && keptWeb.canGoBack()) {
            keptWeb.goBack();
            return;
        }
        if (deviceDetail && "status".equals(currentTab)) {
            deviceDetail = false;
            currentTab = "supervised";
            buildUi();
            return;
        }
        if (!"status".equals(currentTab)) {
            currentTab = "status";
            buildUi();
            return;
        }
        super.onBackPressed();
    }

    private void showEntry(LinearLayout cardView) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(18), dp(28), dp(18), dp(30));
        scroll.addView(root);
        root.addView(logoView(96));
        root.addView(text(Store.configText(this, "app_name", "שמירה") + " " + VERSION, 34, PRIMARY, true));
        root.addView(text("טלפון מוגן, עם מפקח שאתה בוחר", 16, MUTED, false));
        root.addView(cardView);
        buildOtaCard(root);
        Net.fetchGlobalConfig(this);
        rootFrame = scroll;
        setContentView(scroll);
    }

    private LinearLayout buildRoleChoiceCard() {
        LinearLayout c = card();
        c.addView(text("איזה צד זה הטלפון הזה?", 20, INK, true));
        c.addView(text("מתקינים את אותה אפליקציה בשני הטלפונים. בטלפון שמגנים עליו בוחרים ״מפוקח״, ובטלפון של האדם המפקח בוחרים ״מפקח״.", 15, MUTED, false));
        Button protectedBtn = button("📱 אני מפוקח — זה הטלפון המוגן", true);
        protectedBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { entryRole = Store.ROLE_PROTECTED; buildUi(); }
        });
        c.addView(protectedBtn);
        Button guardianBtn = button("🛡 אני מפקח", false);
        guardianBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { entryRole = Store.ROLE_GUARDIAN; buildUi(); }
        });
        c.addView(guardianBtn);
        return c;
    }

    private LinearLayout registrationCard() {
        LinearLayout c = card();
        c.addView(text("הרשמה", 22, INK, true));
        c.addView(text("כדי שהמפקח יזהה את המכשיר שלך, מלא שם ומספר טלפון.", 15, MUTED, false));
        c.addView(input("שם מלא", "reg_name", "", false));
        c.addView(input("מספר טלפון (למשל 050-1234567)", "reg_phone", "", false));
        Button save = button("המשך", true);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String name = inputValue("reg_name");
                final String phone = inputValue("reg_phone");
                if (name.length() < 2) { toast("מלא שם"); return; }
                if (phone.replaceAll("[^0-9]", "").length() < 9) {
                    toast("מלא מספר טלפון תקין"); return;
                }
                Store.setRegistration(MainActivity.this, name, phone);
                if (Store.ROLE_PROTECTED.equals(Store.role(MainActivity.this))) {
                    GuardService.sendStatus(MainActivity.this);
                    GuardService.sendPing(MainActivity.this, Store.code(MainActivity.this));
                }
                buildUi();
            }
        });
        c.addView(save);
        return c;
    }

    private String protectedMode = "create";

    private JSONObject pendingInvite;
    private String pendingInviteCode = "";

    private void startGoogle(final String role) {
        pendingGoogleRole = role;
        try {
            GoogleSignInOptions opts = new GoogleSignInOptions.Builder(
                    GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(Fb.WEB_CLIENT_ID).requestEmail().build();
            GoogleSignInClient client = GoogleSignIn.getClient(this, opts);
            client.signOut();
            startActivityForResult(client.getSignInIntent(), RC_GOOGLE);
        } catch (Throwable t) { showErrorDialog("שגיאת Google", t); }
    }

    private LinearLayout protectedAccountCard() {
        LinearLayout c = card();
        c.addView(text("משתמש מפוקח", 22, INK, true));
        c.addView(text("קודם התחבר עם חשבון Google שלך. אחרי ההתחברות תזין את קוד החיבור שקיבלת מהמפקח הראשי, והוא ייבדק בשרת המאובטח ויישרף. בלי מיילים ובלי סיסמאות.", 15, MUTED, false));
        Button go = button("התחבר עם Google", true);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startGoogle(Store.ROLE_PROTECTED); }
        });
        c.addView(go);
        Button switchSide = button("🛡 אני מפקח", false);
        switchSide.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { entryRole = Store.ROLE_GUARDIAN; forceEntry = true; buildUi(); }
        });
        c.addView(switchSide);
        return c;
    }


    private LinearLayout accountCard() {
        LinearLayout c = card();
        c.addView(text("חשבון מפקח", 22, INK, true));
        c.addView(text("קודם התחבר עם חשבון Google שלך. המפקח הראשי נכנס ישירות. מפקח תחתיי: אחרי ההתחברות תזין את הקוד שקיבלת מהמפקח הראשי, והוא ייבדק בשרת המאובטח ויישרף.", 15, MUTED, false));
        Button go = button("התחבר עם Google", true);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startGoogle(Store.ROLE_GUARDIAN); }
        });
        c.addView(go);
        Button switchSide = button("📱 אני מפוקח — זה הטלפון המוגן", false);
        switchSide.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { entryRole = Store.ROLE_PROTECTED; forceEntry = true; buildUi(); }
        });
        c.addView(switchSide);
        return c;
    }


    // ---------------- kosher store (protected main screen) ----------------
    /** Verify downloaded OTA APK before the installer window opens:
     *  sha256 must match ota.json, package must be ours, and the signing
     *  certificate must match the installed app. Returns error or null. */
    private String verifyUpdateApk(java.io.File apk) {
        try {
            String expected = Store.configText(this, "ota_sha256", "")
                    .trim().toLowerCase();
            if (expected.length() != 64)
                return "חסר גיבוב SHA-256 לעדכון — אי אפשר לאמת אותו";
            java.security.MessageDigest md =
                    java.security.MessageDigest.getInstance("SHA-256");
            java.io.FileInputStream fis = new java.io.FileInputStream(apk);
            byte[] buf = new byte[16384]; int n;
            while ((n = fis.read(buf)) > 0) md.update(buf, 0, n);
            fis.close();
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            if (!expected.equals(sb.toString()))
                return "גיבוב הקובץ לא תואם — ההורדה פגומה או מזויפת";
            // BOTH flags: getPackageArchiveInfo() returns signingInfo==null
            // on several Android versions (28/29, 33) when only
            // GET_SIGNING_CERTIFICATES is passed, so a valid update read as
            // zero certs and was rejected. GET_SIGNATURES makes the archive
            // signer readable; the cert is still compared below.
            int flags = android.content.pm.PackageManager.GET_SIGNATURES
                    | (android.os.Build.VERSION.SDK_INT >= 28
                    ? android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                    : 0);
            android.content.pm.PackageInfo archive = getPackageManager()
                    .getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (archive == null) return "הקובץ שהורד אינו APK תקין";
            if (!getPackageName().equals(archive.packageName))
                return "העדכון שייך לאפליקציה אחרת";
            android.content.pm.PackageInfo installed = getPackageManager()
                    .getPackageInfo(getPackageName(), flags);
            java.util.Set<String> mine = signingDigests(installed);
            java.util.Set<String> theirs = signingDigests(archive);
            if (mine.isEmpty() || theirs.isEmpty() || !mine.equals(theirs)) {
                android.util.Log.w("Shmira", "OTA sig mismatch mine="
                        + mine.size() + " theirs=" + theirs.size());
                return "חתימת העדכון לא תואמת לחתימת שמירה";
            }
            return null;
        } catch (Exception e) {
            return "אימות העדכון נכשל: " + e.getMessage();
        }
    }

    private java.util.Set<String> signingDigests(
            android.content.pm.PackageInfo info) throws Exception {
        java.util.Set<String> out = new java.util.HashSet<String>();
        // Union of every readable source, current signers only (not the
        // certificate history, which can differ between installed/archive
        // reads): signingInfo when populated, plus the legacy signatures
        // field, which is how the archive signer is exposed on versions
        // where signingInfo stays null for archive files.
        java.util.List<android.content.pm.Signature> all =
                new java.util.ArrayList<android.content.pm.Signature>();
        if (android.os.Build.VERSION.SDK_INT >= 28
                && info.signingInfo != null) {
            android.content.pm.Signature[] cur =
                    info.signingInfo.getApkContentsSigners();
            if (cur == null || cur.length == 0)
                cur = info.signingInfo.getSigningCertificateHistory();
            if (cur != null) java.util.Collections.addAll(all, cur);
        }
        if (info.signatures != null)
            java.util.Collections.addAll(all, info.signatures);
        for (android.content.pm.Signature s : all) {
            java.security.MessageDigest md =
                    java.security.MessageDigest.getInstance("SHA-256");
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest(s.toByteArray()))
                sb.append(String.format("%02x", b));
            out.add(sb.toString());
        }
        return out;
    }

    /** Download the new APK inside the app and open the installer. */
    private void downloadAndInstallUpdate(final String url) {
        // Installer window opens only after sha256 + signature verify below.
        applyTheme();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(rounded(CARD, 22));
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        box.addView(text("⬇️ מוריד עדכון…", 20, INK, true));
        final TextView sizeText = text("מתחבר לשרת…", 15, MUTED, false);
        box.addView(sizeText);
        final android.widget.ProgressBar bar = new android.widget.ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(18));
        barLp.setMargins(0, dp(16), 0, dp(8));
        bar.setLayoutParams(barLp);
        box.addView(bar);
        final TextView pctText = text("0%", 17, PRIMARY, true);
        pctText.setGravity(Gravity.CENTER);
        box.addView(pctText);
        final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
            .setView(box).setCancelable(true).create();
        if (dialog.getWindow() != null)
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        dialog.show();
        new Thread(new Runnable() {
            public void run() {
                try {
                    java.io.File dir = new java.io.File(getCacheDir(), "updates");
                    if (!dir.exists()) dir.mkdirs();
                    final java.io.File apk = new java.io.File(dir, "shmira-update.apk");
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                        new java.net.URL(url).openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(60000);
                    conn.setInstanceFollowRedirects(true);
                    final long total = conn.getContentLengthLong();
                    java.io.InputStream in = conn.getInputStream();
                    java.io.FileOutputStream out = new java.io.FileOutputStream(apk);
                    byte[] buf = new byte[16384];
                    int n; long done = 0; long lastUi = 0;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (System.currentTimeMillis() - lastUi > 150) {
                            lastUi = System.currentTimeMillis();
                            final long fDone = done;
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    int pct = total > 0 ? (int) (fDone * 100 / total) : 0;
                                    bar.setProgress(pct);
                                    pctText.setText(pct + "%");
                                    sizeText.setText(String.format(java.util.Locale.US,
                                        "%.1f MB מתוך %.1f MB", fDone / 1048576.0,
                                        total > 0 ? total / 1048576.0 : 0));
                                }
                            });
                        }
                    }
                    out.close(); in.close();
                    final String verifyError = verifyUpdateApk(apk);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            bar.setProgress(100);
                            pctText.setText("100% ✓");
                            dialog.dismiss();
                            if (verifyError != null) {
                                try { apk.delete(); } catch (Exception ignored) {}
                                toast("⛔ העדכון נדחה: " + verifyError);
                                return;
                            }
                            Store.setUpdateInstallWindow(MainActivity.this, 5);
                            try {
                                android.net.Uri uri = UpdateProvider.uriFor(
                                    MainActivity.this, apk);
                                Intent i = new Intent(Intent.ACTION_VIEW);
                                i.setDataAndType(uri,
                                    "application/vnd.android.package-archive");
                                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    | Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(i);
                            } catch (Exception e) {
                                toast("לא הצלחתי לפתוח את ההתקנה: " + e.getMessage());
                            }
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            dialog.dismiss();
                            toast("ההורדה נכשלה: " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private interface CodeCallback { void run(String code); }
    private void promptRequestCode(final CodeCallback cb) {
        final EditText input = new EditText(this);
        input.setHint("הכנס קוד בקשה");
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
            | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
            .setTitle("קוד בקשה")
            .setMessage(Store.requestCode(this).length() < 4
                ? "עוד לא קבעת קוד בקשה. בחר קוד אישי של לפחות 4 ספרות — הוא יישמר וישמש לשליחת בקשות."
                : "כדי לשלוח בקשת אישור צריך להזין את קוד הבקשה שנקבע בהרשמה.")
            .setView(input)
            .setPositiveButton("שלח בקשה", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    String code = input.getText().toString().trim();
                    if (code.length() == 0) { toast("בלי קוד אי אפשר לשלוח בקשה"); return; }
                    if (Store.requestCode(MainActivity.this).length() < 4) {
                        if (code.length() < 4) { toast("קוד בקשה לפחות 4 תווים"); return; }
                        Store.setRequestCode(MainActivity.this, code);
                        toast("קוד הבקשה נשמר ✓");
                    }
                    cb.run(code);
                }
            })
            .setNegativeButton("ביטול", null)
            .show();
    }

    static boolean isNewer(String ota, String cur) {
        try {
            String[] a = ota.split("\\."), b = cur.split("\\.");
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                int x = i < a.length ? Integer.parseInt(a[i].replaceAll("[^0-9]", "")) : 0;
                int y = i < b.length ? Integer.parseInt(b[i].replaceAll("[^0-9]", "")) : 0;
                if (x != y) return x > y;
            }
            return false;
        } catch (Exception e) { return !ota.equals(cur); }
    }

    private void buildOtaCard(LinearLayout root) {
        String otaVer = Store.configText(this, "ota_version", "");
        String otaUrl = Store.configText(this, "ota_url", "");
        if (otaVer.length() == 0 || otaUrl.length() == 0 || !isNewer(otaVer, VERSION)) return;
        LinearLayout ota = card();
        ota.addView(text("⬆️ עדכון גרסה זמין: " + otaVer, 20, PRIMARY, true));
        String notes = Store.configText(this, "ota_notes", "");
        if (notes.length() > 0) ota.addView(text(notes, 15, MUTED, false));
        Button upd = button(Store.configBool(this, "ota_force", false)
            ? "עדכן עכשיו (חובה)" : "עדכן עכשיו", true);
        final String url = otaUrl;
        upd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { downloadAndInstallUpdate(url); }
        });
        ota.addView(upd);
        root.addView(ota);
    }

    private void buildCustomPages(LinearLayout root) {
        JSONArray pages = Store.config(this).optJSONArray("pages");
        if (pages == null || pages.length() == 0) {
            LinearLayout c = card();
            c.addView(text("אין עמודים עדיין", 18, INK, true));
            root.addView(c);
            return;
        }
        for (int i = 0; i < pages.length(); i++) {
            JSONObject pg = pages.optJSONObject(i);
            if (pg == null) continue;
            LinearLayout c = card();
            c.addView(text(pg.optString("icon", "📄") + " " + pg.optString("title"), 20, PRIMARY, true));
            c.addView(text(pg.optString("body"), 16, INK, false));
            root.addView(c);
        }
    }

    private void buildInbox(LinearLayout root) {
        JSONArray inbox = Store.inbox(this);
        if (inbox.length() == 0) return;
        LinearLayout c = card();
        c.addView(text("📩 הודעות מהמפקח", 19, INK, true));
        for (int i = 0; i < inbox.length() && i < 5; i++) {
            JSONObject m = inbox.optJSONObject(i);
            if (m == null) continue;
            c.addView(text(m.optString("title"), 16, INK, true));
            c.addView(text(m.optString("body"), 15, MUTED, false));
        }
        root.addView(c);
    }


    // ---------- Kosher browser: whitelist-only WebView ----------
    // BEGIN GENERATED SITES (data/registry.json)
    private static final String[] DEFAULT_SITES = {
        "jdn.co.il", "kore.co.il", "kikar.co.il", "bhol.co.il",
        "hm-news.co.il", "ch10.co.il", "emess.co.il", "prog.co.il",
        "safeportal.co.il", "hamichlol.org.il", "sefaria.org.il", "din.org.il",
        "yeshiva.org.il", "kolhalashon.com", "hidabroot.org", "beinenu.com",
        "chabadpedia.co.il", "feldheim.co.il", "oz-vehadar.net", "hbooks.co.il",
        "sefer.org.il", "hasofer.co.il", "mishkan-hatchelet.co.il", "yefe.co.il",
        "keter-books.co.il", "gov.il", "kolzchut.org.il", "btl.gov.il",
        "taxes.gov.il", "israelpost.co.il", "clalit.co.il", "maccabi4u.co.il",
        "meuhedet.co.il", "leumit.co.il", "leumi.co.il", "bankhapoalim.co.il",
        "discountbank.co.il", "mizrahi-tefahot.co.il", "mercantile.co.il", "fibi.co.il",
        "bank-yahav.co.il", "pagi.co.il", "rail.co.il", "egged.co.il",
        "dan.co.il", "kavim-t.com", "moovitapp.com", "maps.google.com",
        "duckduckgo.com"
    };
    private static final String[] INFRA_SITES = {
        "fonts.googleapis.com", "fonts.gstatic.com", "cdnjs.cloudflare.com", "ajax.googleapis.com",
        "code.jquery.com", "challenges.cloudflare.com", "www.google.com", "www.gstatic.com"
    };
    // END GENERATED SITES
    private String lastBlockedSite = "";
    private static android.webkit.WebView keptWeb;
    private android.widget.ProgressBar browserProgress;
    private Button navBackBtn, navFwdBtn, navReloadBtn;
    private boolean browserLoading;
    private boolean siteAllowed(String url) {
        try {
            String host = new java.net.URL(url).getHost().toLowerCase();
            // Server lists from hosting/config.json (generated from the
            // same registry): default_sites opens the site itself, not
            // only sub-resources; allowed_sites is supervisor-approved.
            for (String key : new String[]{"allowed_sites", "default_sites"}) {
                org.json.JSONArray extra = Store.config(this).optJSONArray(key);
                if (extra != null) for (int i = 0; i < extra.length(); i++) {
                    String d = extra.optString(i).toLowerCase();
                    if (d.length() > 0 && (host.equals(d) || host.endsWith("." + d)))
                        return true;
                }
            }
            for (String d : DEFAULT_SITES)
                if (host.equals(d) || host.endsWith("." + d)) return true;
        } catch (Exception ignored) {}
        return false;
    }
    private void buildBrowser(LinearLayout root) {
        LinearLayout c = card();
        c.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        clp.setMargins(0, 0, 0, 0);
        c.setLayoutParams(clp);
        final android.webkit.WebView web = keptWeb != null ? keptWeb
            : new android.webkit.WebView(this);
        keptWeb = web;
        if (web.getParent() != null)
            ((android.view.ViewGroup) web.getParent()).removeView(web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.getSettings().setTextZoom(100);
        web.getSettings().setSupportMultipleWindows(false);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
        android.webkit.CookieManager.getInstance().setAcceptCookie(true);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setDownloadListener(new android.webkit.DownloadListener() {
            public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                String low = url == null ? "" : url.toLowerCase();
                if (low.endsWith(".pdf") || (mime != null && mime.startsWith("image/")))
                    toast("הורדה מותרת רק לקבצי PDF ותמונות מאתרים מאושרים");
                else toast("⛔ הורדת קבצים חסומה בדפדפן הכשר");
            }
        });
        web.getSettings().setDisplayZoomControls(false);
        final android.widget.EditText addr = input("חפש או הזן כתובת אתר", "browser_addr", "", false);
        addr.setSingleLine(true);
        addr.setContentDescription("שורת כתובת וחיפוש בדפדפן הכשר");
        web.setContentDescription("דפדפן כשר");
        web.setWebChromeClient(new android.webkit.WebChromeClient() {
            public void onProgressChanged(android.webkit.WebView view, int progress) {
                if (browserProgress != null) {
                    browserProgress.setProgress(progress);
                    browserProgress.setVisibility(progress >= 100 ? View.GONE : View.VISIBLE);
                }
                browserLoading = progress < 100;
                updateNavButtons(view);
            }
        });
        web.setWebViewClient(new android.webkit.WebViewClient() {
            public boolean shouldOverrideUrlLoading(android.webkit.WebView view,
                    android.webkit.WebResourceRequest req) {
                String url = req.getUrl().toString();
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    toast("⛔ קישור חסום");
                    return true;
                }
                if (siteAllowed(url)) return false;
                try { lastBlockedSite = new java.net.URL(url).getHost(); }
                catch (Exception ignored) { lastBlockedSite = url; }
                showBlockedSiteDialog(lastBlockedSite);
                return true;
            }
            public android.webkit.WebResourceResponse shouldInterceptRequest(
                    android.webkit.WebView view, android.webkit.WebResourceRequest req) {
                String url = req.getUrl().toString();
                if (siteAllowed(url)) return null;
                try {
                    String host = new java.net.URL(url).getHost().toLowerCase();
                    for (String d : INFRA_SITES)
                        if (host.equals(d) || host.endsWith("." + d)) return null;
                    org.json.JSONArray infra = Store.config(MainActivity.this)
                        .optJSONArray("infra_sites");
                    if (infra != null) {
                        for (int i = 0; i < infra.length(); i++) {
                            String d = infra.optString(i);
                            if (host.equals(d) || host.endsWith("." + d)) return null;
                        }
                    }
                    org.json.JSONArray sites = Store.config(MainActivity.this)
                        .optJSONArray("default_sites");
                    if (sites != null) {
                        for (int i = 0; i < sites.length(); i++) {
                            String d = sites.optString(i);
                            if (host.equals(d) || host.endsWith("." + d)) return null;
                        }
                    }
                } catch (Exception ignored) {}
                String low = url.toLowerCase();
                String path = low.split("\\?")[0];
                if (path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg")
                        || path.endsWith(".gif") || path.endsWith(".webp")
                        || path.endsWith(".svg") || path.endsWith(".css")
                        || path.endsWith(".woff") || path.endsWith(".woff2")
                        || path.endsWith(".ttf") || path.endsWith(".ico"))
                    return null;
                return new android.webkit.WebResourceResponse("text/plain", "utf-8",
                    new java.io.ByteArrayInputStream(new byte[0]));
            }
            public void onPageStarted(android.webkit.WebView view, String url,
                    android.graphics.Bitmap favicon) {
                if (url != null && siteAllowed(url)) {
                    getSharedPreferences("shmira", MODE_PRIVATE).edit()
                        .putString("browser_last_url", url).apply();
                    if (!url.contains("duckduckgo.com")) addr.setText(url);
                }
            }
            public void onPageFinished(android.webkit.WebView view, String url) {
                if (url != null) {
                    getSharedPreferences("shmira", MODE_PRIVATE).edit()
                        .putString("browser_last_url", url).apply();
                    if (!url.contains("duckduckgo.com")) addr.setText(url);
                    browserLoading = false;
                    updateNavButtons(view);
                }
            }
        });
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        Button go = button("🔍", true);
        go.setTextSize(18);
        go.setPadding(0, 0, 0, 0);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String t = addr.getText().toString().trim();
                if (t.length() == 0) return;
                if (t.contains(".") && !t.contains(" ")) {
                    String url = t.startsWith("http") ? t : "https://" + t;
                    if (siteAllowed(url)) web.loadUrl(url);
                    else {
                        try { lastBlockedSite = new java.net.URL(url).getHost(); }
                        catch (Exception ignored) { lastBlockedSite = t; }
                        showBlockedSiteDialog(lastBlockedSite);
                    }
                } else {
                    try {
                        web.loadUrl("https://html.duckduckgo.com/html/?q="
                            + java.net.URLEncoder.encode(t, "UTF-8"));
                    } catch (Exception ignored) {}
                }
            }
        });
        go.setContentDescription("עבור לכתובת או חפש");
        // Fixed, equal-height row: address field fills, search button is a
        // compact 56x48dp square. No top margins (input()/button() add
        // their own), so nothing is clipped or taller than its neighbour.
        LinearLayout.LayoutParams addrLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        addrLp.setMargins(0, 0, 0, 0);
        addr.setLayoutParams(addrLp);
        addr.setPadding(dp(14), 0, dp(14), 0);
        addr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(dp(56), dp(48));
        goLp.setMargins(dp(6), 0, 0, 0);
        bar.addView(addr, addrLp);
        bar.addView(go, goLp);
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        String[] labels = {"🏠", "←", "→", "🔄", "⭐", "🔖", "📂", "🔍"};
        String[] descs = {"דף הבית של הדפדפן", "אחורה", "קדימה", "רענון או עצירה",
            "שמור סימנייה", "סימניות", "קטגוריות אתרים", "חיפוש"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = button(labels[i], false);
            b.setTextSize(20);
            b.setSingleLine(true);
            b.setContentDescription(descs[idx]);
            b.setMinHeight(dp(48));
            b.setMinWidth(dp(48));
            b.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            b.setPadding(0, dp(4), 0, dp(4));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            blp.setMargins(0, 0, 0, 0);
            b.setLayoutParams(blp);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (idx == 0) web.loadUrl("https://html.duckduckgo.com/html/");
                    else if (idx == 1) { if (web.canGoBack()) web.goBack(); }
                    else if (idx == 2) { if (web.canGoForward()) web.goForward(); }
                    else if (idx == 3) { if (browserLoading) web.stopLoading(); else web.reload(); }
                    else if (idx == 4) saveBookmark(web.getTitle(), web.getUrl());
                    else if (idx == 5) showBookmarks(web);
                    else if (idx == 6) showSiteCategories(web);
                    else showBrowserSearch(web);
                }
            });
            if (idx == 1) navBackBtn = b;
            if (idx == 2) navFwdBtn = b;
            if (idx == 3) navReloadBtn = b;
            tools.addView(b, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        // Flexible height: WebView takes all space between the address
        // bar and the fixed bottom toolbar (no fixed dp, no scrolling).
        web.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        web.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                return false;
            }
        });
        browserProgress = new android.widget.ProgressBar(this, null,
            android.R.attr.progressBarStyleHorizontal);
        browserProgress.setMax(100);
        browserProgress.setVisibility(View.GONE);
        c.addView(bar);
        c.addView(browserProgress, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));
        c.addView(web);
        tools.setBackgroundColor(CARD);
        c.addView(tools, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(c);
        if (web.getUrl() == null) {
            String lastUrl = getSharedPreferences("shmira", MODE_PRIVATE)
                .getString("browser_last_url", "");
            web.loadUrl(lastUrl.length() > 0 && siteAllowed(lastUrl)
                ? lastUrl : "https://html.duckduckgo.com/html/");
        }
    }


    private void updateNavButtons(android.webkit.WebView web) {
        if (navBackBtn != null) {
            navBackBtn.setEnabled(web.canGoBack());
            navBackBtn.setAlpha(web.canGoBack() ? 1f : 0.35f);
        }
        if (navFwdBtn != null) {
            navFwdBtn.setEnabled(web.canGoForward());
            navFwdBtn.setAlpha(web.canGoForward() ? 1f : 0.35f);
        }
        if (navReloadBtn != null) navReloadBtn.setText(browserLoading ? "✕" : "🔄");
    }
    private void showBrowserSearch(final android.webkit.WebView web) {
        final android.widget.EditText q = input("חפש או הזן כתובת אתר", "browser_search", "", false);
        new AlertDialog.Builder(this)
            .setTitle("🔍 חיפוש")
            .setView(q)
            .setPositiveButton("חפש", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    String t = q.getText().toString().trim();
                    if (t.length() == 0) return;
                    if (t.contains(".") && !t.contains(" ")) {
                        String url = t.startsWith("http") ? t : "https://" + t;
                        if (siteAllowed(url)) web.loadUrl(url);
                        else {
                            try { lastBlockedSite = new java.net.URL(url).getHost(); }
                            catch (Exception ignored) { lastBlockedSite = t; }
                            showBlockedSiteDialog(lastBlockedSite);
                        }
                    } else {
                        try {
                            web.loadUrl("https://html.duckduckgo.com/html/?q="
                                + java.net.URLEncoder.encode(t, "UTF-8"));
                        } catch (Exception ignored) {}
                    }
                }
            })
            .setNegativeButton("ביטול", null).show();
    }
    private void showBlockedSiteDialog(final String site) {
        new AlertDialog.Builder(this)
            .setTitle("⛔ אתר חסום")
            .setMessage("האתר " + site + " לא נמצא ברשימת האתרים המאושרים.\n\nאפשר לבקש מהמפקח לאשר אותו.")
            .setPositiveButton("✉️ בקש אישור מהמפקח",
                new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        sendSiteRequest(site);
                    }
                })
            .setNegativeButton("סגור", null)
            .show();
    }

    // BEGIN GENERATED SITE CATEGORIES (data/registry.json)
    private static final String[][] SITE_CATEGORIES = {
        {"📰 חדשות וקהילה חרדית", "jdn.co.il|חדשות JDN", "kore.co.il|כל רגע", "kikar.co.il|כיכר השבת", "bhol.co.il|בחדרי חרדים", "hm-news.co.il|המחדש", "ch10.co.il|חרדים10", "emess.co.il|אמס / קול חי", "prog.co.il|פרוג", "safeportal.co.il|פורטל בטוח"},
        {"📖 תורה ויהדות", "hamichlol.org.il|המכלול", "sefaria.org.il|ספריא", "din.org.il|דין — שאל את הרב", "yeshiva.org.il|ישיבה", "kolhalashon.com|קול הלשון", "hidabroot.org|הידברות", "beinenu.com|בינינו", "chabadpedia.co.il|חב״דפדיה"},
        {"📚 ספרי קודש ותשמישי קדושה", "feldheim.co.il|פלדהיים", "oz-vehadar.net|עוז והדר", "hbooks.co.il|אוצר החכמה", "sefer.org.il|מאגרי ספרים", "hasofer.co.il|הסופר", "mishkan-hatchelet.co.il|משכן התכלת", "yefe.co.il|יפה נוף", "keter-books.co.il|ספרי כתר"},
        {"🏛 ממשלה ובריאות", "gov.il|ממשל זמין", "kolzchut.org.il|כל-זכות", "btl.gov.il|ביטוח לאומי", "taxes.gov.il|רשות המסים", "israelpost.co.il|דואר ישראל", "clalit.co.il|כללית", "maccabi4u.co.il|מכבי", "meuhedet.co.il|מאוחדת", "leumit.co.il|לאומית"},
        {"🏦 בנקים ופיננסים", "leumi.co.il|לאומי", "bankhapoalim.co.il|הפועלים", "discountbank.co.il|דיסקונט", "mizrahi-tefahot.co.il|מזרחי טפחות", "mercantile.co.il|מרכנתיל", "fibi.co.il|הבינלאומי", "bank-yahav.co.il|יהב", "pagi.co.il|פאגי"},
        {"🚌 תחבורה וניווט", "rail.co.il|רכבת ישראל", "egged.co.il|אגד", "dan.co.il|דן", "kavim-t.com|קווים", "moovitapp.com|מוביט", "maps.google.com|מפות גוגל"}
    };
    // END GENERATED SITE CATEGORIES
    private void showSiteCategories(final android.webkit.WebView web) {
        String[] cats = new String[SITE_CATEGORIES.length + 1];
        for (int i = 0; i < SITE_CATEGORIES.length; i++) cats[i] = SITE_CATEGORIES[i][0];
        cats[SITE_CATEGORIES.length] = "✅ אתרים שאושרו לך";
        new AlertDialog.Builder(this)
            .setTitle("📂 אתרים מותרים")
            .setItems(cats, new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int which) {
                    if (which == SITE_CATEGORIES.length) {
                        org.json.JSONArray extra = Store.config(MainActivity.this)
                            .optJSONArray("allowed_sites");
                        if (extra == null || extra.length() == 0) {
                            toast("עדיין אין אתרים נוספים שאושרו");
                            return;
                        }
                        final String[] names = new String[extra.length()];
                        for (int i = 0; i < extra.length(); i++) names[i] = extra.optString(i);
                        new AlertDialog.Builder(MainActivity.this)
                            .setTitle("✅ אתרים שאושרו לך")
                            .setItems(names, new android.content.DialogInterface.OnClickListener() {
                                public void onClick(android.content.DialogInterface d2, int w2) {
                                    web.loadUrl("https://" + names[w2]);
                                }
                            })
                            .setNegativeButton("סגור", null).show();
                        return;
                    }
                    final String[] row = SITE_CATEGORIES[which];
                    String[] names = new String[row.length - 1];
                    for (int i = 1; i < row.length; i++)
                        names[i - 1] = row[i].split("\\|")[1];
                    new AlertDialog.Builder(MainActivity.this)
                        .setTitle(row[0])
                        .setItems(names, new android.content.DialogInterface.OnClickListener() {
                            public void onClick(android.content.DialogInterface d2, int w2) {
                                web.loadUrl("https://" + row[w2 + 1].split("\\|")[0]);
                            }
                        })
                        .setNegativeButton("סגור", null).show();
                }
            })
            .setNegativeButton("סגור", null).show();
    }
    private void saveBookmark(String title, String url) {
        if (url == null || url.length() == 0 || url.contains("duckduckgo.com")) {
            toast("פתח אתר קודם, ואז שמור סימנייה");
            return;
        }
        try {
            String raw = getSharedPreferences("shmira", MODE_PRIVATE)
                .getString("bookmarks", "[]");
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                if (url.equals(arr.getJSONObject(i).optString("url"))) {
                    toast("הדף כבר שמור בסימניות ⭐");
                    return;
                }
            }
            JSONObject o = new JSONObject();
            o.put("id", System.currentTimeMillis());
            o.put("title", title == null || title.length() == 0 ? url : title);
            o.put("url", url);
            arr.put(o);
            getSharedPreferences("shmira", MODE_PRIVATE).edit()
                .putString("bookmarks", arr.toString()).apply();
            toast("⭐ הסימנייה נשמרה");
        } catch (Exception ignored) { toast("שמירה נכשלה"); }
    }
    private void showBookmarks(final android.webkit.WebView web) {
        try {
            String raw = getSharedPreferences("shmira", MODE_PRIVATE)
                .getString("bookmarks", "[]");
            org.json.JSONArray rawArr = new org.json.JSONArray(raw);
            org.json.JSONArray dedup = new org.json.JSONArray();
            java.util.Set<String> seen = new java.util.HashSet<String>();
            for (int i = 0; i < rawArr.length(); i++) {
                JSONObject o = rawArr.getJSONObject(i);
                if (seen.add(o.optString("url"))) dedup.put(o);
            }
            if (dedup.length() != rawArr.length())
                getSharedPreferences("shmira", MODE_PRIVATE).edit()
                    .putString("bookmarks", dedup.toString()).apply();
            final org.json.JSONArray arr = dedup;
            if (arr.length() == 0) { toast("אין סימניות שמורות — לחץ ⭐ לשמירה"); return; }
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(dp(8), dp(8), dp(8), dp(8));
            final AlertDialog[] dlg = new AlertDialog[1];
            for (int i = 0; i < arr.length(); i++) {
                final int idx = i;
                final JSONObject bm = arr.getJSONObject(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                TextView name = text("⭐ " + bm.optString("title"), 16, android.graphics.Color.BLACK, false);
                name.setPadding(dp(8), dp(12), dp(8), dp(12));
                name.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        String url = bm.optString("url");
                        if (dlg[0] != null) dlg[0].dismiss();
                        if (siteAllowed(url)) web.loadUrl(url);
                        else showBlockedSiteDialog(url);
                    }
                });
                TextView del = text("🗑", 18, android.graphics.Color.BLACK, false);
                del.setPadding(dp(10), dp(10), dp(10), dp(10));
                del.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        new AlertDialog.Builder(MainActivity.this)
                            .setTitle("מחיקת סימנייה")
                            .setMessage("למחוק את \"" + bm.optString("title") + "\"?")
                            .setPositiveButton("מחק", new android.content.DialogInterface.OnClickListener() {
                                public void onClick(android.content.DialogInterface d, int w) {
                                    try {
                                        org.json.JSONArray out = new org.json.JSONArray();
                                        for (int j = 0; j < arr.length(); j++)
                                            if (j != idx) out.put(arr.getJSONObject(j));
                                        getSharedPreferences("shmira", MODE_PRIVATE).edit()
                                            .putString("bookmarks", out.toString()).apply();
                                        toast("הסימנייה נמחקה");
                                        if (dlg[0] != null) dlg[0].dismiss();
                                        showBookmarks(web);
                                    } catch (Exception ignored) {}
                                }
                            })
                            .setNegativeButton("ביטול", null).show();
                    }
                });
                row.addView(name, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(del);
                list.addView(row);
            }
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.addView(list);
            dlg[0] = new AlertDialog.Builder(this)
                .setTitle("🔖 סימניות")
                .setView(sv)
                .setNegativeButton("סגור", null)
                .show();
        } catch (Exception ignored) {}
    }

    private void sendSiteRequest(final String site) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        final android.widget.EditText reasonIn = input("סיבה (לא חובה) — למשל לימודים/עבודה", "site_req_reason", "", false);
        final android.widget.EditText codeIn = input("קוד בקשה אישי", "site_req_code", "", false);
        form.addView(reasonIn);
        form.addView(codeIn);
        codeIn.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
            | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
            .setTitle("בקשת אישור אתר")
            .setMessage("לבקש מהמפקח לאשר את " + site + "?")
            .setView(form)
            .setPositiveButton("שלח בקשה", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    String entered = codeIn.getText().toString().trim();
                    String mine = Store.requestCode(MainActivity.this);
                    boolean ok = mine.length() > 0 && mine.equals(entered);
                    try {
                        JSONObject o = new JSONObject();
                        String reqId = java.util.UUID.randomUUID().toString();
                        o.put("id", reqId);
                        o.put("type", "request");
                        o.put("req_id", reqId);
                        o.put("pkg", "site:" + site);
                        o.put("label", "אישור אתר: " + site);
                        o.put("code_entered", entered);
                        o.put("entered_code", entered);
                        o.put("name", Store.myName(MainActivity.this));
                        o.put("owner", Store.myName(MainActivity.this));
                        o.put("device", Store.deviceName(MainActivity.this));
                        o.put("phone", Store.myPhone(MainActivity.this));
                        o.put("username", Fb.email(MainActivity.this));
                        o.put("reason", reasonIn.getText().toString().trim());
                        o.put("status", "pending");
                        o.put("ts", System.currentTimeMillis());
                        o.put("from", Store.ROLE_PROTECTED);
                        Net.publish(MainActivity.this, o);
                        // Stage 1: mirror to Firestore like app requests.
                        try {
                            JSONObject r = new JSONObject(o.toString());
                            r.put("email", Fb.email(MainActivity.this));
                            r.put("device_code", Store.code(MainActivity.this));
                            Fs.writeDoc(MainActivity.this, "requests", reqId, r);
                        } catch (Exception ignored) {}
                        toast("הבקשה נשלחה למנהל וממתינה לאישור ✉️");
                    } catch (Exception ignored) { toast("שליחה נכשלה"); }
                }
            })
            .setNegativeButton("ביטול", null)
            .show();
    }

    // ---- store layout helpers (30.12.2026): dense grid, category jump,
    // quick-access favorites, long-press menu. Layout only. ----
    private int storeColumns() {
        float w = getResources().getDisplayMetrics().widthPixels
            / getResources().getDisplayMetrics().density;
        return w < 340 ? 3 : 4;
    }
    private java.util.Set<String> storeFavorites() {
        return new java.util.HashSet<String>(getSharedPreferences("shmira", MODE_PRIVATE)
            .getStringSet("store_favorites", new java.util.HashSet<String>()));
    }
    private boolean isStoreFavorite(String pkg) { return storeFavorites().contains(pkg); }
    private void toggleStoreFavorite(Catalog.Item item) {
        java.util.Set<String> fav = storeFavorites();
        if (fav.contains(item.pkg)) {
            fav.remove(item.pkg);
            toast("הוסר מהגישה המהירה");
        } else {
            if (fav.size() >= 8) { toast("הגישה המהירה מלאה (8) — הסר קודם אחת"); return; }
            fav.add(item.pkg);
            toast("נוסף לגישה המהירה ⭐");
        }
        getSharedPreferences("shmira", MODE_PRIVATE).edit()
            .putStringSet("store_favorites", fav).apply();
        buildUi();
    }
    private android.graphics.drawable.Drawable tileBackground() {
        GradientDrawable normal = rounded(CARD, 14);
        normal.setStroke(dp(1), BORDER);
        GradientDrawable pressed = rounded(INPUT_BG, 14);
        pressed.setStroke(dp(1), PRIMARY);
        android.graphics.drawable.StateListDrawable st =
            new android.graphics.drawable.StateListDrawable();
        st.addState(new int[]{android.R.attr.state_pressed}, pressed);
        st.addState(new int[]{}, normal);
        return st;
    }
    private void scrollToStoreHeader(final View h) {
        if (h == null || currentScroll == null) return;
        currentScroll.postDelayed(new Runnable() {
            public void run() {
                if (currentScroll != null)
                    currentScroll.smoothScrollTo(0, Math.max(0, h.getTop() - dp(6)));
            }
        }, 70);
    }
    /** Horizontal category chips; tapping a chip jumps straight to that
     *  category header in the grid below. */
    private View categoryChipBar(java.util.List<String> cats,
            final java.util.Map<String, View> headersByCat, final EditText search) {
        android.widget.HorizontalScrollView hsv =
            new android.widget.HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setPadding(dp(2), dp(6), dp(2), dp(2));
        final java.util.List<TextView> chips = new java.util.ArrayList<TextView>();
        java.util.List<String> all = new java.util.ArrayList<String>();
        all.add("הכל");
        all.addAll(cats);
        for (final String cat : all) {
            final TextView chip = text(cat, 14, INK, true);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setMinHeight(dp(48));
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            chip.setBackground(rounded(INPUT_BG, 999));
            chip.setContentDescription("קפוץ לקטגוריה " + cat);
            chip.setFocusable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(3), 0, dp(3), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    for (TextView c : chips) {
                        c.setBackground(rounded(INPUT_BG, 999));
                        c.setTextColor(INK);
                    }
                    chip.setBackground(rounded(PRIMARY, 999));
                    chip.setTextColor(android.graphics.Color.WHITE);
                    if (search != null && search.getText().length() > 0)
                        search.setText("");
                    if ("הכל".equals(cat)) {
                        if (currentScroll != null)
                            currentScroll.postDelayed(new Runnable() {
                                public void run() {
                                    if (currentScroll != null)
                                        currentScroll.smoothScrollTo(0, 0);
                                }
                            }, 70);
                    } else {
                        scrollToStoreHeader(headersByCat.get(cat));
                    }
                }
            });
            chips.add(chip);
            bar.addView(chip);
        }
        hsv.addView(bar);
        return hsv;
    }
    private void addTileRows(LinearLayout container,
            java.util.List<Catalog.Item> list, String tag, boolean guardian,
            java.util.List<LinearLayout> rows) {
        int cols = storeColumns();
        LinearLayout row = null;
        int inRow = 0;
        for (Catalog.Item item : list) {
            if (row == null || inRow == cols) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                row.setTag(tag);
                container.addView(row);
                rows.add(row);
                inRow = 0;
            }
            row.addView(guardian ? guardianStoreTile(item) : storeTile(item));
            inRow++;
        }
        if (row != null) while (row.getChildCount() < cols) {
            View spacer = new View(this);
            spacer.setTag("spacer");
            LinearLayout.LayoutParams slp =
                new LinearLayout.LayoutParams(0, 1, 1f);
            slp.setMargins(dp(2), dp(2), dp(2), dp(2));
            row.addView(spacer, slp);
        }
    }
    /** Quick-access favorites first, then every category with its header. */
    private void addStoreGrid(LinearLayout container,
            java.util.List<Catalog.Item> items, boolean guardian,
            java.util.List<View> headers, java.util.List<LinearLayout> rows,
            java.util.Map<String, View> headersByCat) {
        java.util.Set<String> fav = storeFavorites();
        java.util.List<Catalog.Item> favItems = new java.util.ArrayList<Catalog.Item>();
        for (Catalog.Item it : items)
            if (fav.contains(it.pkg) && favItems.size() < 8) favItems.add(it);
        if (!favItems.isEmpty()) {
            TextView h = text("⭐ גישה מהירה", 16, SUCCESS, true);
            h.setPadding(0, dp(10), 0, dp(2));
            h.setTag("⭐ גישה מהירה");
            container.addView(h);
            headers.add(h);
            headersByCat.put("⭐ גישה מהירה", h);
            addTileRows(container, favItems, "⭐ גישה מהירה", guardian, rows);
        } else {
            TextView hint = text("⭐ לחיצה ארוכה על אפליקציה — הוספה לגישה מהירה",
                13, MUTED, false);
            hint.setPadding(0, dp(8), 0, 0);
            container.addView(hint);
        }
        java.util.Map<String, java.util.List<Catalog.Item>> byCat =
            new java.util.LinkedHashMap<String, java.util.List<Catalog.Item>>();
        for (Catalog.Item it : items) {
            java.util.List<Catalog.Item> l = byCat.get(it.category);
            if (l == null) { l = new java.util.ArrayList<Catalog.Item>(); byCat.put(it.category, l); }
            l.add(it);
        }
        for (java.util.Map.Entry<String, java.util.List<Catalog.Item>> e : byCat.entrySet()) {
            TextView h = text(e.getKey() + " (" + e.getValue().size() + ")", 16, SUCCESS, true);
            h.setPadding(0, dp(14), 0, dp(2));
            h.setTag(e.getKey());
            container.addView(h);
            headers.add(h);
            headersByCat.put(e.getKey(), h);
            addTileRows(container, e.getValue(), e.getKey(), guardian, rows);
        }
    }
    private java.util.List<String> storeCategories(java.util.List<Catalog.Item> items) {
        java.util.List<String> cats = new java.util.ArrayList<String>();
        java.util.Set<String> fav = storeFavorites();
        boolean hasFav = false;
        for (Catalog.Item it : items) {
            if (fav.contains(it.pkg)) hasFav = true;
            if (!cats.contains(it.category)) cats.add(it.category);
        }
        if (hasFav) cats.add(0, "⭐ גישה מהירה");
        return cats;
    }
    private void attachStoreSearch(EditText search,
            final java.util.List<View> headers,
            final java.util.List<LinearLayout> rows, final TextView emptyView) {
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence cs, int a, int b, int c) {}
            public void onTextChanged(CharSequence cs, int a, int b, int c) {
                String q = cs.toString().trim().toLowerCase();
                boolean anyRow = false;
                for (LinearLayout r : rows) {
                    boolean any = false;
                    for (int i = 0; i < r.getChildCount(); i++) {
                        View tile = r.getChildAt(i);
                        Object tag = tile.getTag();
                        if ("spacer".equals(tag)) { tile.setVisibility(View.VISIBLE); continue; }
                        boolean match = q.length() == 0
                            || (tag != null && tag.toString().toLowerCase().contains(q));
                        tile.setVisibility(match ? View.VISIBLE : View.GONE);
                        if (match) any = true;
                    }
                    r.setVisibility(any ? View.VISIBLE : View.GONE);
                    if (any) anyRow = true;
                }
                for (View h : headers) {
                    boolean any = false;
                    for (LinearLayout r : rows) {
                        if (h.getTag().equals(r.getTag())
                                && r.getVisibility() == View.VISIBLE) { any = true; break; }
                    }
                    h.setVisibility(any ? View.VISIBLE : View.GONE);
                }
                if (emptyView != null)
                    emptyView.setVisibility(q.length() > 0 && !anyRow
                        ? View.VISIBLE : View.GONE);
            }
            public void afterTextChanged(Editable e) {}
        });
        // Re-apply a restored search text after a rebuild (e.g. favorite toggle).
        if (search.getText().length() > 0) search.setText(search.getText());
    }
    private void openPlayPage(Catalog.Item item) {
        try {
            Intent market = new Intent(Intent.ACTION_VIEW,
                Uri.parse("market://details?id=" + item.pkg));
            market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(market);
        } catch (Exception e) {
            try {
                Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://play.google.com/store/apps/details?id=" + item.pkg));
                web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(web);
            } catch (Exception e2) { toast("Google Play לא נמצא במכשיר הזה"); }
        }
    }

    private void buildStore(LinearLayout container) {
        container.addView(text("🏪 האפליקציות שלי", 20, INK, true));
        container.addView(text("אפליקציות מאושרות בלבד. לחיצה פותחת או מתקינה דרך "
            + "Google Play בעמוד שלה בלבד.", 13, MUTED, false));
        final EditText search = input("🔍 חיפוש בחנות…", "search_store", "", false);
        container.addView(search);
        java.util.List<Catalog.Item> storeItems =
            new java.util.ArrayList<Catalog.Item>(Catalog.all(this));
        org.json.JSONArray white = Store.config(this).optJSONArray("whitelist_apps");
        if (white != null) {
            for (int i = 0; i < white.length(); i++) {
                String pkg = white.optString(i);
                boolean found = false;
                for (Catalog.Item it : storeItems) if (it.pkg.equals(pkg)) { found = true; break; }
                if (!found && pkg.length() > 0 && !pkg.startsWith("site:")
                        && !Store.basicAllowed(this, pkg)
                        && !Store.alwaysAllowed(this, pkg))
                    storeItems.add(new Catalog.Item(appLabelFor(pkg), pkg,
                        "אושר לכולם", pkg, "🌍"));
            }
        }
        sortStoreItems(storeItems);
        final java.util.List<View> headers = new java.util.ArrayList<View>();
        final java.util.List<LinearLayout> rows = new java.util.ArrayList<LinearLayout>();
        final java.util.Map<String, View> headersByCat =
            new java.util.HashMap<String, View>();
        container.addView(categoryChipBar(storeCategories(storeItems), headersByCat, search));
        addStoreGrid(container, storeItems, false, headers, rows, headersByCat);
        TextView empty = text("לא נמצאו אפליקציות בחיפוש הזה", 14, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, dp(18), 0, dp(18));
        empty.setVisibility(View.GONE);
        container.addView(empty);
        attachStoreSearch(search, headers, rows, empty);
    }

    private View storeTile(final Catalog.Item item) {
        boolean installed = Store.isInstalled(this, item.pkg);
        boolean allowed = Store.canOpen(this, item.pkg);
        boolean guardianBlocked = Store.guardianBlocked(this, item.pkg);

        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setBackground(tileBackground());
        tile.setPadding(dp(4), dp(8), dp(4), dp(6));
        tile.setMinimumHeight(dp(112));
        tile.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        tile.setLayoutParams(lp);
        tile.setTag(item.name + " " + item.desc + " " + item.category);

        ImageView icon = new ImageView(this);
        int iconSize = dp(48);
        icon.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
        boolean iconSet = false;
        if (installed) {
            try {
                icon.setImageDrawable(getPackageManager().getApplicationIcon(item.pkg));
                iconSet = true;
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        }
        if (!iconSet) {
            int resId = getResources().getIdentifier(
                Catalog.iconResName(item.pkg), "drawable", getPackageName());
            if (resId != 0) { icon.setImageResource(resId); iconSet = true; }
        }
        if (iconSet) tile.addView(icon);
        else tile.addView(text(item.icon, 34, INK, false));

        TextView name = text(item.name, 13, INK, true);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setMinLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, dp(5), 0, 0);
        tile.addView(name);

        String status;
        int statusColor;
        boolean needsInstallApproval = !installed && Store.protectionOn(this)
            && !Store.isAllowed(this, item.pkg) && !Store.basicAllowed(item.pkg);
        if (needsInstallApproval) { status = "בקש אישור"; statusColor = WARN; }
        else if (!installed && !guardianBlocked) { status = "⬇ התקן"; statusColor = SUCCESS; }
        else if (installed && Store.basicAllowed(item.pkg) && !guardianBlocked) {
            status = "פתוח ✓"; statusColor = SUCCESS;
        }
        else if (installed && allowed) { status = "פתח"; statusColor = MUTED; }
        else { status = "בקש אישור"; statusColor = WARN; }
        if (isStoreFavorite(item.pkg)) status = "⭐ " + status;
        TextView st = text(status, 11, statusColor, true);
        st.setGravity(Gravity.CENTER);
        st.setSingleLine(true);
        st.setPadding(0, dp(2), 0, 0);
        tile.setContentDescription(item.name + ", " + status);
        tile.addView(st);

        tile.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { storeTileClick(item); }
        });
        tile.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                final java.util.List<String> opts = new java.util.ArrayList<String>();
                opts.add(Store.isInstalled(MainActivity.this, item.pkg)
                    && Store.canOpen(MainActivity.this, item.pkg) ? "פתח" : "פתח / התקן / בקש אישור");
                opts.add(isStoreFavorite(item.pkg)
                    ? "הסר מהגישה המהירה" : "⭐ הוסף לגישה מהירה");
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle(item.name)
                    .setItems(opts.toArray(new String[0]),
                        new android.content.DialogInterface.OnClickListener() {
                            public void onClick(android.content.DialogInterface d, int w) {
                                if (w == 0) storeTileClick(item);
                                else toggleStoreFavorite(item);
                            }
                        })
                    .show();
                return true;
            }
        });
        return tile;
    }

    private void storeTileClick(final Catalog.Item item) {
        if (!Store.isInstalled(this, item.pkg)
                && Store.protectionOn(this)
                && !Store.isAllowed(this, item.pkg)
                && !Store.basicAllowed(item.pkg)) {
            promptRequestCode(new CodeCallback() {
                public void run(String code) {
                    GuardService.sendRequest(MainActivity.this, item.pkg,
                        "התקנה מהחנות: " + item.name, code);
                    toast("נשלחה בקשת אישור התקנה למפקח");
                }
            });
        } else if (!Store.isInstalled(this, item.pkg)
                && !Store.guardianBlocked(this, item.pkg)) {
            installFromStore(item);
        } else if (Store.isInstalled(this, item.pkg)
                && Store.canOpen(this, item.pkg)) {
            openApp(item);
        } else {
            promptRequestCode(new CodeCallback() {
                public void run(String code) {
                    GuardService.sendRequest(MainActivity.this, item.pkg, item.name, code);
                    toast("הבקשה נשלחה למפקח");
                }
            });
        }
    }

    private void openApp(Catalog.Item item) {
        Intent i = getPackageManager().getLaunchIntentForPackage(item.pkg);
        if (i == null) { toast("לא הצלחתי לפתוח את " + item.name); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    private void installFromStore(Catalog.Item item) {
        if (Store.guardianBlocked(this, item.pkg)) {
            GuardService.sendRequest(this, item.pkg, item.name);
            toast("המפקח חסם את האפליקציה הזו — נשלחה אליו בקשת אישור");
            return;
        }
        if (Store.protectionOn(this) && !Store.accessibilityOn(this)) {
            toast("הפעל קודם נגישות בהגדרות — בלי זה אי אפשר לסגור את Google Play אחרי ההתקנה");
            currentTab = "settings"; buildUi();
            return;
        }
        // Open a 10-minute install session: Play Store is allowed only for this,
        // the chosen app becomes approved, and the session closes on install.
        Store.setPendingInstall(this, item.pkg, 10);
        Store.log(this, "מתקין מהחנות הכשרה: " + item.name);
        try {
            JSONObject o = Net.base(this, "installing");
            o.put("pkg", item.pkg);
            o.put("label", item.name);
            o.put("device", Store.deviceName(this));
            Net.publish(this, o);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }

        Intent market = new Intent(Intent.ACTION_VIEW,
            Uri.parse("market://details?id=" + item.pkg));
        market.setPackage(Catalog.PLAY_STORE_PKG);
        market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(market);
            toast("לחץ ״התקן״ ב־Google Play. בסיום ההתקנה החנות תיסגר לבד");
        } catch (Exception e) {
            try {
                Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://play.google.com/store/apps/details?id=" + item.pkg));
                web.setPackage(Catalog.PLAY_STORE_PKG);
                web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(web);
            } catch (Exception e2) {
                Store.clearPendingInstall(this);
                Store.setTempApp(this, Catalog.PLAY_STORE_PKG, 0);
                toast("Google Play לא נמצא במכשיר הזה");
            }
        }
    }

    private String linkText() {
        long last = Store.lastGuardianSeen(this);
        if (last == 0) return "עוד לא אושר מהמפקח";
        long mins = (System.currentTimeMillis() - last) / 60000L;
        if (mins < 16) return "מחובר ✓ (אושר לפני " + Math.max(0, mins) + " דקות)";
        return "לא התקבלה תשובה מהמפקח כבר " + mins + " דקות ⚠";
    }

    private String lastSeenText(long last) { return lastSeenText(last, 0); }

    private String lastSeenText(long last, long fail) {
        if (fail > last) return "לא ענה בבדיקה האחרונה ✗";
        if (last == 0) return "עוד לא נראה";
        long mins = (System.currentTimeMillis() - last) / 60000L;
        if (mins < 70) return "מחובר ✓";
        if (mins < 60) return "נראה לפני " + mins + " דקות";
        return "נראה לפני " + (mins / 60) + " שעות";
    }

    /** The no-Google test user cannot talk to Firestore, so it must never
     *  be shown as "not answering" — it is a local test device. */
    private boolean isTestDevice(JSONObject d) {
        if (d == null) return false;
        String hay = (d.optString("name") + " " + d.optString("username")
            + " " + d.optString("email") + " " + d.optString("phone")).toLowerCase();
        return hay.contains("בדיקה") || hay.contains("test@shmira")
            || hay.contains("0500000000");
    }
    private boolean deviceConnected(JSONObject d) {
        if (d == null) return false;
        long last = d.optLong("last");
        return last > 0 && d.optLong("fail") <= last
            && System.currentTimeMillis() - last < 70 * 60000L;
    }

    // ---------------- protected ----------------
    private boolean wizardShown = false;
    private void showSetupWizard() {
        if (wizardShown) return;
        wizardShown = true;
        final String[] steps = {
            "שלב 1: הפעל נגישות לשמירה",
            "שלב 2: אשר התראות",
            "שלב 3: בטל חיסכון סוללה לשמירה",
            "שלב 4: הפעל הגנה מהסרה וקבע קוד בקשה אישי בהגדרות"
        };
        new AlertDialog.Builder(this)
            .setTitle("🧭 אשף התקנה")
            .setMessage("כדי שההגנה תעבוד, השלם את הצעדים:\n\n"
                + steps[0] + "\n" + steps[1] + "\n" + steps[2] + "\n" + steps[3])
            .setPositiveButton("פתח הגדרות נגישות", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    try { startActivity(new Intent(
                        android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                }
            })
            .setNeutralButton("הגדרות סוללה", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    try { startActivity(new Intent(
                        android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                    catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                }
            })
            .setNegativeButton("אחר כך", null)
            .show();
    }

    private void buildProtectedStatus(LinearLayout root) {
        boolean on = Store.protectionOn(this);
        boolean acc = Store.accessibilityOn(this);
        boolean admin = Store.deviceAdminOn(this);
        long tempAll = Store.tempAllUntil(this);
        long now = System.currentTimeMillis();

        boolean ready = on && acc && admin;
        if (Fb.email(this).length() > 0) {
            LinearLayout mailCard = card();
            mailCard.addView(text("👤 מחובר כ: " + Fb.email(this), 15, MUTED, false));
            root.addView(mailCard);
        }
        if (!ready) showSetupWizard();
        if (Store.myPhone(this).length() < 9 && !wizardShown) {
            wizardShown = true;
            final android.widget.EditText phoneIn = new android.widget.EditText(this);
            phoneIn.setHint("מספר טלפון");
            phoneIn.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
            new AlertDialog.Builder(this).setTitle("📞 מספר טלפון חובה")
                .setMessage("כדי להתחבר למפקח חובה להוסיף מספר טלפון.")
                .setView(phoneIn).setCancelable(true)
                .setPositiveButton("שמור", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        final String ph = phoneIn.getText().toString().trim();
                        if (ph.length() < 9) { toast("הזן מספר טלפון תקין"); buildUi(); return; }
                        toast("בודק אם המספר כבר קיים במערכת…");
                        Invite.checkPhoneTaken(MainActivity.this, ph, new Invite.Callback() {
                            public void done(final boolean taken, JSONObject invite, String message) {
                                runOnUiThread(new Runnable() {
                                    public void run() {
                                        if (taken) {
                                            toast("מספר הטלפון כבר רשום במערכת — אי אפשר להמשיך");
                                        } else {
                                            Store.setMyPhone(MainActivity.this, ph);
                                            Invite.publishRegistration(MainActivity.this);
                                            toast("הטלפון נשמר ✓");
                                        }
                                        buildUi();
                                    }
                                });
                            }
                        });
                    }
                }).show();
        }
        LinearLayout status = card();
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView shield = logoView(84);
        LinearLayout.LayoutParams shieldLp = (LinearLayout.LayoutParams) shield.getLayoutParams();
        shieldLp.gravity = Gravity.CENTER_HORIZONTAL;
        shieldLp.setMargins(0, 0, 0, dp(6));
        status.addView(shield);
        TextView big = text(ready ? "המכשיר מוגן ופעיל" : "ההגנה לא פעילה במלואה", 24,
            ready ? SUCCESS : WARN, true);
        big.setGravity(Gravity.CENTER);
        status.addView(big);
        String sub = "הגנה: " + (on ? "פעילה ✓" : "כבויה ✗")
            + "  •  נגישות: " + (acc ? "פעילה ✓" : "כבויה ✗")
            + "  •  הגנה מהסרה: " + (admin ? "פעילה ✓" : "כבויה ✗")
            + "\nחיבור למפקח: " + linkText();
        if (tempAll > now) {
            sub += "\nהכול פתוח זמנית עוד " + Math.max(1, (tempAll - now) / 60000) + " דקות";
        }
        if (Store.hasPin(this)) sub += "\nקוד ניהול של המפקח: מוגדר ✓";
        TextView subView = text(sub, 15, MUTED, false);
        subView.setGravity(Gravity.CENTER);
        status.addView(subView);
        root.addView(status);

        if (!ready) {
            LinearLayout wiz = card();
            wiz.addView(text("🧭 אשף התקנה — נשארו צעדים", 19, INK, true));
            wiz.addView(text((acc ? "✓" : "1.") + " הפעל נגישות לשמירה בהגדרות המכשיר", 16, MUTED, false));
            if (!acc) {
                Button b1 = button("פתח הגדרות נגישות", true);
                b1.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        try { startActivity(new Intent(
                            android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                        catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    }
                });
                wiz.addView(b1);
            }
            wiz.addView(text((on ? "✓" : "2.") + " הפעל הגנה (המפקח יכול גם מרחוק)", 16, MUTED, false));
            wiz.addView(text((admin ? "✓" : "3.") + " הפעל הגנה מהסרה בהגדרות — בלי זה אפשר להסיר את שמירה", 16, MUTED, false));
            if (!admin) {
                Button bAdmin = button("הפעל הגנה מהסרה", true);
                bAdmin.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { requestDeviceAdmin(); }
                });
                wiz.addView(bAdmin);
            }
            wiz.addView(text("אשר התראות כדי לקבל תשובות מהמפקח", 16, MUTED, false));
            root.addView(wiz);
        }

        // plan + daily stats
        LinearLayout plan = card();
        plan.addView(text("מסלול נוכחי: " + Store.configText(this, "plan_name", "מורחב"), 18, INK, true));
        plan.addView(text("חנות כשרה, אפליקציות מאושרות על ידי המפקח, בקשות אישור בזמן אמת.", 15, MUTED, false));
        root.addView(plan);
        buildOtaCard(root);
        buildInbox(root);

        int approvedInstalled = 0;
        for (Catalog.Item item : Catalog.all()) {
            if (Store.isInstalled(this, item.pkg) && Store.canOpen(this, item.pkg)) approvedInstalled++;
        }
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout s1 = card();
        s1.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView n1 = text(String.valueOf(Store.blockedToday(this)), 30, DANGER, true);
        n1.setGravity(Gravity.CENTER); s1.addView(n1);
        TextView l1 = text("ניסיונות שנחסמו היום", 14, MUTED, false);
        l1.setGravity(Gravity.CENTER); s1.addView(l1);
        LinearLayout s2 = card();
        s2.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView n2 = text(String.valueOf(approvedInstalled), 30, SUCCESS, true);
        n2.setGravity(Gravity.CENTER); s2.addView(n2);
        TextView l2 = text("אפליקציות מאושרות מותקנות", 14, MUTED, false);
        l2.setGravity(Gravity.CENTER); s2.addView(l2);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half.setMargins(dp(4), dp(12), dp(4), 0);
        stats.addView(s1, half);
        stats.addView(s2, new LinearLayout.LayoutParams(half));
        root.addView(stats);

        LinearLayout shortcuts = card();
        Button toStore = button("🏪 לחנות הכשרה", true);
        toStore.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { currentTab = "store"; buildUi(); }
        });
        shortcuts.addView(toStore);
        Button toReq = button("✉️ בקשת אישור לאפליקציה או אתר", false);
        toReq.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { currentTab = "requests"; buildUi(); }
        });
        shortcuts.addView(toReq);
        root.addView(shortcuts);

        if (Store.guardianLinkOk(this)) return; // connected: no pairing UI
        LinearLayout pair = card();
        pair.addView(text("חיבור למפקח", 19, INK, true));
        pair.addView(text("שלח את הקוד הזה למפקח. הוא מזין אותו אצלו באפליקציה, ומאז הוא יכול לאשר, לפתוח ולנהל מרחוק.", 15, MUTED, false));
        TextView codeView = text(Store.displayCode(Store.code(this)), 24, SUCCESS, true);
        codeView.setGravity(Gravity.CENTER);
        codeView.setPadding(0, dp(12), 0, dp(4));
        pair.addView(codeView);
        pair.addView(input("שם המכשיר (למשל: הטלפון של אייל)", "name", Store.deviceName(this), false));
        Button resend = button("📡 שלח שוב את פרטיי למפקח", true);
        resend.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                GuardService.start(MainActivity.this);
                GuardService.announce(MainActivity.this);
                GuardService.sendStatus(MainActivity.this);
                toast("נשלח ✓ עכשיו הוסף אותי אצל המפקח עם הקוד");
            }
        });
        pair.addView(resend);
        Button share = button("שלח את הקוד למפקח", false);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Store.setDeviceName(MainActivity.this, inputValue("name"));
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT,
                    "קוד החיבור לשמירה שלי: " + Store.displayCode(Store.code(MainActivity.this))
                    + "\nפתח את אפליקציית שמירה, בחר ״אני המפקח״ והזן את הקוד.");
                startActivity(Intent.createChooser(i, "שליחת קוד למפקח"));
            }
        });
        pair.addView(share);
        root.addView(pair);

    }


    private void requestDeviceAdmin() {
        DevicePolicyManager dpm = (DevicePolicyManager)
            getSystemService(DEVICE_POLICY_SERVICE);
        ComponentName admin = new ComponentName(this, AdminReceiver.class);
        if (dpm != null && dpm.isAdminActive(admin)) {
            toast("הגנה מהסרה כבר פעילה ✓"); return;
        }
        Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin);
        i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            "מונע הסרה של שמירה בלי אישור מפקח, ומאפשר למפקח לנעול את המכשיר מרחוק. בלי איפוס מכשיר.");
        try { startActivity(i); }
        catch (Exception e) { toast("לא הצלחתי לפתוח"); }
    }

    /** Removal-protection card: always visible in protected settings,
     *  so authorized removal has exactly one path — supervisor PIN
     *  here, or a supervisor command. No PIN set = no local removal. */
    private void buildAdminCard(LinearLayout root) {
        final boolean adminOn = Store.deviceAdminOn(this);
        LinearLayout c = card();
        c.addView(text("🛡️ הגנה מהסרה", 19, INK, true));
        c.addView(text(adminOn
            ? "פעילה ✓ — אי אפשר להסיר את שמירה. כיבוי בלי אישור מפקח שולח התראה מידית למפקח."
            : "כבויה ✗ — אפשר להסיר את שמירה מהמכשיר. הפעל אותה כדי לסגור את הדרך הזו.",
            15, adminOn ? SUCCESS : DANGER, false));
        if (!adminOn) {
            Button b = button("הפעל הגנה מהסרה", true);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { requestDeviceAdmin(); }
            });
            c.addView(b);
        } else {
            Button b = button("כיבוי הגנה מהסרה — רק עם קוד מפקח", false);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (!Store.hasPin(MainActivity.this)) {
                        toast("לא נקבע קוד ניהול — רק המפקח יכול לאשר כיבוי, מהטלפון שלו או מהפאנל");
                        return;
                    }
                    requirePin(new PinCallback() {
                        public void run() {
                            confirmDestructive("כיבוי הגנה מהסרה",
                                "לכבות את הגנה מהסרה? אחר כך יהיה אפשר להסיר את שמירה מהמכשיר.",
                                new Runnable() { public void run() {
                                    Store.authorizeAdminRemoval(
                                        MainActivity.this, 10);
                                    DevicePolicyManager dpm =
                                        (DevicePolicyManager) getSystemService(
                                            DEVICE_POLICY_SERVICE);
                                    if (dpm != null) dpm.removeActiveAdmin(
                                        new ComponentName(MainActivity.this,
                                            AdminReceiver.class));
                                    Store.log(MainActivity.this,
                                        "הגנת ההסרה כובתה עם קוד מפקח");
                                    GuardService.sendStatus(MainActivity.this);
                                    buildUi();
                                } });
                        }
                    });
                }
            });
            c.addView(b);
        }
        root.addView(c);
    }

    private void buildProtectedSettings(LinearLayout root) {
        if (getSharedPreferences("shmira_session", MODE_PRIVATE).getBoolean("kicked", false)) {
            LinearLayout kicked = card();
            kicked.addView(text("החשבון עבר למכשיר אחר", 19, DANGER, true));
            kicked.addView(text("המכשיר הזה נותק אוטומטית. כדי לחזור, בקש קוד חדש מהמפקח.", 15, MUTED, false));
            root.addView(kicked);
        }
        LinearLayout transfer = card();
        transfer.addView(text("📱 מעבר למכשיר חדש", 18, INK, true));
        transfer.addView(text("חשבון אחד מותר רק על מכשיר אחד. שלח בקשה למפקח להעביר את ההגנה למכשיר חדש.", 14, MUTED, false));
        Button transferBtn = button("שלח בקשת מעבר למכשיר חדש", true);
        transferBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    JSONObject o = Net.base(MainActivity.this, "request");
                    o.put("req_id", String.valueOf(System.currentTimeMillis()));
                    o.put("pkg", "");
                    o.put("label", "בקשת מעבר למכשיר חדש");
                    o.put("entered_code", Store.requestCode(MainActivity.this));
                    o.put("status", "pending");
                    o.put("email", Fb.email(MainActivity.this));
                    o.put("device_code", Store.code(MainActivity.this));
                    o.put("device", Store.deviceName(MainActivity.this));
                    o.put("owner", Store.myName(MainActivity.this));
                    Fs.writeDoc(MainActivity.this, "requests",
                        o.optString("id"), o);
                    toast("הבקשה נשלחה למפקח ✓");
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            }
        });
        transfer.addView(transferBtn);
        transfer.addView(text("🆔 מזהה המכשיר שלי: " + android.provider.Settings.Secure.getString(
            getContentResolver(), android.provider.Settings.Secure.ANDROID_ID), 13, MUTED, false));
        root.addView(transfer);
        buildUpdateCheckCard(root);
        buildAdminCard(root);
        LinearLayout delCard = card();
        delCard.addView(text("מחיקת חשבון ונתונים", 18, INK, true));
        delCard.addView(text("אפשר לבקש מהמפקח למחוק את החשבון וכל הנתונים מהשרת: מכשיר, בקשות ואירועים.", 14, MUTED, false));
        Button delReq = button("שלח בקשת מחיקת חשבון ונתונים", false);
        delReq.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmDestructive("בקשת מחיקה",
                    "לשלוח למפקח בקשה למחוק את החשבון וכל הנתונים מהשרת?",
                    new Runnable() { public void run() {
                        try {
                            JSONObject o = Net.base(MainActivity.this, "request");
                            o.put("req_id", String.valueOf(System.currentTimeMillis()));
                            o.put("pkg", "");
                            o.put("label", "בקשת מחיקת חשבון ונתונים");
                            o.put("entered_code", Store.requestCode(MainActivity.this));
                            o.put("status", "pending");
                            o.put("email", Fb.email(MainActivity.this));
                            o.put("device_code", Store.code(MainActivity.this));
                            o.put("device", Store.deviceName(MainActivity.this));
                            o.put("owner", Store.myName(MainActivity.this));
                            Fs.writeDoc(MainActivity.this, "requests",
                                o.optString("id"), o);
                            toast("הבקשה נשלחה למפקח ✓");
                        } catch (Exception ignored) {
                            android.util.Log.w("Shmira", "ignored", ignored);
                        }
                    } });
            }
        });
        delCard.addView(delReq);
        root.addView(delCard);
        boolean on = Store.protectionOn(this);
        boolean acc = Store.accessibilityOn(this);
        PowerManager pm0 = (PowerManager) getSystemService(POWER_SERVICE);
        boolean batteryOk = pm0 != null && pm0.isIgnoringBatteryOptimizations(getPackageName());
        DevicePolicyManager dpm0 = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        boolean adminOk = dpm0 != null
            && dpm0.isAdminActive(new ComponentName(this, AdminReceiver.class));
        boolean setupDone = on && acc && batteryOk && adminOk;
        LinearLayout setup = card();
        if (!setupDone) {
        setup.addView(text("הפעלה", 19, INK, true));
        setup.addView(text("1. הפעל נגישות לשמירה (מזהה רק איזו אפליקציה נפתחת, לא קורא תוכן)\n2. אשר לאפליקציה לעבוד ברקע בלי חיסכון סוללה\n3. הפעל הגנה מהסרה (מונעת הסרה בלי אישור מפקח)\n4. הדלק את ההגנה", 15, MUTED, false));

        Button accBtn = button(acc ? "נגישות פעילה ✓" : "הפעל נגישות", !acc);
        accBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                catch (Exception e) { toast("לא הצלחתי לפתוח הגדרות נגישות"); }
            }
        });
        if (!acc) setup.addView(accBtn);

        Button batteryBtn = button("אפשר עבודה ברקע (בלי חיסכון סוללה)", false);
        batteryBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                    if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
                        toast("כבר מאושר ✓");
                        return;
                    }
                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Exception e) { toast("פתח ידנית: הגדרות ← סוללה ← שמירה ← ללא הגבלה"); }
            }
        });
        if (!batteryOk) setup.addView(batteryBtn);

        final DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        final ComponentName admin = new ComponentName(this, AdminReceiver.class);
        boolean adminOn = dpm != null && dpm.isAdminActive(admin);
        Button adminBtn = button(adminOn ? "הגנה מהסרה פעילה ✓" : "הפעל הגנה מהסרה", false);
        adminBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (dpm != null && dpm.isAdminActive(admin)) { toast("כבר פעיל ✓"); return; }
                Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin);
                i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "מונע הסרה של שמירה בלי אישור, ומאפשר למפקח לנעול את המכשיר מרחוק.");
                try { startActivity(i); } catch (Exception e) { toast("לא הצלחתי לפתוח"); }
            }
        });
        if (!adminOk) setup.addView(adminBtn);

        Button toggle = button(on ? "כבה הגנה" : "הדלק הגנה", !on);
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (Store.protectionOn(MainActivity.this)) {
                    if (!Store.hasPin(MainActivity.this)) {
                        toast("רק המפקח יכול לכבות את ההגנה — מהטלפון שלו, או עם קוד ניהול שהוא קבע");
                        return;
                    }
                    requirePin(new PinCallback() {
                        public void run() {
                          confirmDestructive("כיבוי הגנה",
                            "לכבות את ההגנה? כל האפליקציות ייפתחו.",
                            new Runnable() { public void run() {
                            Store.setProtectionOn(MainActivity.this, false);
                            Store.log(MainActivity.this, "ההגנה כובתה במכשיר");
                            GuardService.sendStatus(MainActivity.this);
                            buildUi();
                            } });
                        }
                    });
                } else {
                    if (!Store.accessibilityOn(MainActivity.this)) {
                        toast("קודם הפעל נגישות — בלי זה אי אפשר לחסום");
                        try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                        catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                        return;
                    }
                    Store.setDeviceName(MainActivity.this, inputValue("name"));
                    Store.setProtectionOn(MainActivity.this, true);
                    GuardService.start(MainActivity.this);
                    new Thread(new Runnable() {
                        public void run() { GuardService.sendApps(MainActivity.this); }
                    }).start();
                    Store.log(MainActivity.this, "ההגנה הופעלה");
                    buildUi();
                }
            }
        });
        setup.addView(toggle);
        root.addView(setup);
        } // setupDone: setup menu hidden entirely

        LinearLayout note = card();
        note.addView(text("כשההגנה דולקת הכול חסום — חוץ מהחייגן ומסך הבית. "
            + "רק המפקח פותח אפליקציות ומאשר התקנות מהחנות, מהטלפון שלו. "
            + "כאן אפשר רק לבקש אישור.", 15, MUTED, false));
        root.addView(note);

        if (Store.ROLE_PROTECTED.equals(Store.role(this))
                && (Store.myPhone(this).length() < 9 || Store.requestCode(this).length() < 4)) {
            LinearLayout cc = card();
            cc.addView(text("השלמת פרטים", 19, INK, true));
            cc.addView(text("כדי שהמפקח יזהה אותך ושתוכל לשלוח בקשות אישור, מלא טלפון וקוד בקשה אישי.", 15, MUTED, false));
            cc.addView(input("מספר טלפון", "comp_phone", Store.myPhone(this), false));
            cc.addView(input("קוד בקשה (לפחות 4 תווים)", "comp_req", "", true));
            Button saveComp = button("שמור", true);
            saveComp.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    String ph = inputValue("comp_phone");
                    String rc = inputValue("comp_req");
                    if (ph.replaceAll("[^0-9]", "").length() < 9) { toast("מלא מספר טלפון תקין"); return; }
                    if (rc.length() < 4) { toast("קוד בקשה לפחות 4 תווים"); return; }
                    Store.setRegistration(MainActivity.this, Store.myName(MainActivity.this), ph);
                    Store.setRequestCode(MainActivity.this, rc);
                    Invite.publishRegistration(MainActivity.this);
                    GuardService.announce(MainActivity.this);
                    toast("נשמר ✓");
                    buildUi();
                }
            });
            cc.addView(saveComp);
            root.addView(cc);
        }
        buildSupportCard(root);
        buildReset(root);
        buildLog(root);
    }

    private void buildUpdateCheckCard(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("עדכון תוכנה", 19, INK, true));
        c.addView(text("גרסה מותקנת: " + VERSION, 15, MUTED, false));
        String otaVer = Store.configText(this, "ota_version", "");
        String otaUrl = Store.configText(this, "ota_url", "");
        if (otaVer.length() > 0 && isNewer(otaVer, VERSION)) {
            c.addView(text("⬆️ זמינה גרסה חדשה: " + otaVer, 17, SUCCESS, true));
            String notes = Store.configText(this, "ota_notes", "");
            if (notes.length() > 0) c.addView(text(notes, 15, MUTED, false));
            if (otaUrl.length() > 0) {
                final String url = otaUrl;
                Button upd = button(Store.configBool(this, "ota_force", false)
                    ? "עדכן עכשיו (חובה)" : "⬇️ עדכן עכשיו", true);
                upd.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { downloadAndInstallUpdate(url); }
                });
                c.addView(upd);
            }
        }
        Button check = button("🔄 בדוק עדכון תוכנה", true);
        check.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showLoading("בודק עדכון…");
                Net.fetchGlobalConfig(MainActivity.this, new Net.ConfigCallback() {
                    public void done(final String ota) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                hideLoading();
                                if (ota.length() > 0 && isNewer(ota, VERSION)) {
                                    toast("נמצא עדכון: " + ota);
                                } else {
                                    toast("אין עדכון חדש — אתה על הגרסה האחרונה (" + VERSION + ")");
                                }
                                buildUi();
                            }
                        });
                    }
                });
            }
        });
        c.addView(check);
        root.addView(c);
    }

    private void buildThemeCard(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("מראה", 19, INK, true));
        Button theme = button(Store.darkMode(this) ? "☀️ מעבר למצב בהיר" : "🌙 מעבר למצב כהה", false);
        theme.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Store.setDarkMode(MainActivity.this, !Store.darkMode(MainActivity.this));
                buildUi();
            }
        });
        c.addView(theme);
        root.addView(c);
    }

    private void buildSupportCard(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("תמיכה", 19, INK, true));
        Button wa = button("💬 תמיכה בוואטסאפ", true);
        wa.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://wa.me/972556837132?text="
                        + android.net.Uri.encode("שלום, אני צריך עזרה עם שמירה")))); }
                catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            }
        });
        c.addView(wa);
        Button priv = button("🔒 מדיניות פרטיות ותנאי שימוש", false);
        priv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW,
                    android.net.Uri.parse(Registry.HOSTING_BASE + "/privacy.html"))); }
                catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            }
        });
        c.addView(priv);
        Button shareLog = button("שלח יומן לאבחון תקלה", false);
        shareLog.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, "יומן שמירה:\n" + Store.logText(MainActivity.this));
                startActivity(Intent.createChooser(i, "שליחת יומן"));
            }
        });
        c.addView(shareLog);
        root.addView(c);
    }

    private void buildMyRequests(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("בקשת אישור", 20, INK, true));
        c.addView(text("כתוב שם של אפליקציה או כתובת אתר, והמפקח יקבל את הבקשה מיד.", 15, MUTED, false));
        c.addView(input("למשל: אפליקציית בנק יהב / www.example.co.il", "req_text", "", false));
        Button send = button("שלח בקשה למפקח", true);
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String t = inputValue("req_text");
                if (t.length() < 2) { toast("כתוב מה אתה מבקש לאשר"); return; }
                final String text = t;
                promptRequestCode(new CodeCallback() {
                    public void run(String code) {
                        GuardService.sendCustomRequest(MainActivity.this, text, code);
                        savedInputs.put("req_text", "");
                        toast("הבקשה נשלחה למפקח");
                        buildUi();
                    }
                });
            }
        });
        c.addView(send);
        root.addView(c);

        JSONArray mine = Store.myRequests(this);
        LinearLayout list = card();
        list.addView(text("הבקשות שלי", 19, INK, true));
        if (mine.length() == 0) {
            list.addView(text("עוד לא שלחת בקשות. בקשות מהחנות או ממסך החסימה יופיעו כאן עם הסטטוס שלהן.", 15, MUTED, false));
        }
        for (int i = 0; i < mine.length(); i++) {
            JSONObject r = mine.optJSONObject(i);
            if (r == null) continue;
            String st = r.optString("status");
            String stText = "approved".equals(st) ? "אושר ✓"
                : "denied".equals(st) ? "נדחה ✗" : "ממתין למפקח…";
            int stColor = "approved".equals(st) ? SUCCESS
                : "denied".equals(st) ? DANGER : WARN;
            list.addView(text(r.optString("label"), 17, INK, true));
            list.addView(text(stText, 15, stColor, true));
        }
        root.addView(list);
    }

    private void buildProtectedApps(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("אפליקציות מאושרות", 19, INK, true));
        c.addView(text("רק המסומנות ייפתחו כשההגנה פעילה. דפדפן, Google Play וההגדרות חסומים אלא אם סימנת אותם."
            + (Store.hasPin(this) ? "\nשינוי דורש את קוד המפקח." : ""), 14, MUTED, false));
        final EditText search = input("חיפוש אפליקציה…", "search_p", "", false);
        c.addView(search);
        Button searchBtn = button("חפש", false);
        searchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { buildUi(); }
        });
        c.addView(searchBtn);

        String q = inputValue("search_p").toLowerCase();
        Set<String> allowed = Store.allowed(this);
        List<Store.AppItem> apps = Store.launchableApps(this);
        int shown = 0;
        for (final Store.AppItem app : apps) {
            if (q.length() > 0 && !app.label.toLowerCase().contains(q)
                    && !app.pkg.toLowerCase().contains(q)) continue;
            shown++;
            final CheckBox cb = new CheckBox(this);
            cb.setText(app.label);
            cb.setTextColor(INK);
            cb.setTextSize(15);
            cb.setChecked(allowed.contains(app.pkg) || Store.alwaysAllowed(this, app.pkg));
            cb.setEnabled(!Store.alwaysAllowed(this, app.pkg));
            cb.setPadding(dp(6), dp(8), dp(6), dp(8));
            cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton buttonView, final boolean isChecked) {
                    if (Store.hasPin(MainActivity.this) && Store.protectionOn(MainActivity.this)) {
                        // revert visually, then ask PIN
                        buttonView.setOnCheckedChangeListener(null);
                        buttonView.setChecked(!isChecked);
                        requirePin(new PinCallback() {
                            public void run() {
                                Store.setAppAllowed(MainActivity.this, app.pkg, isChecked);
                                Store.log(MainActivity.this,
                                    (isChecked ? "אושרה: " : "נחסמה: ") + app.label);
                                buildUi();
                            }
                        });
                        buildUi();
                    } else {
                        Store.setAppAllowed(MainActivity.this, app.pkg, isChecked);
                        Store.log(MainActivity.this, (isChecked ? "אושרה: " : "נחסמה: ") + app.label);
                    }
                }
            });
            c.addView(cb);
        }
        if (shown == 0) c.addView(text("לא נמצאו אפליקציות", 15, MUTED, false));
        root.addView(c);
    }

    // ---------------- guardian ----------------
    private void buildDeviceCategories(LinearLayout root) {
        LinearLayout c1 = card();
        c1.addView(text("📱 מפוקחים", 22, INK, true));
        c1.addView(text(Store.devices(this).length() + " מכשירים בהגנתי", 15, MUTED, false));
        Button b1 = button("פתח רשימת מפוקחים", true);
        b1.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { currentTab = "supervised"; buildUi(); }
        });
        c1.addView(b1);
        root.addView(c1);
        LinearLayout c2 = card();
        c2.addView(text("👮 מפקחים", 22, INK, true));
        c2.addView(text("1 מפקח ראשי", 15, MUTED, false));
        Button b2 = button("פתח רשימת מפקחים", true);
        b2.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { currentTab = "supervisors"; buildUi(); }
        });
        c2.addView(b2);
        root.addView(c2);
    }

    private void buildSupervisors(LinearLayout root) {
        Button back = button("← חזרה לקטגוריות", false);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { currentTab = "devices"; buildUi(); }
        });
        root.addView(back);
        LinearLayout c = card();
        c.addView(text("👮 אייל דנינו — מפקח ראשי", 18, INK, true));
        c.addView(text(Invite.MAIN_EMAIL, 14, MUTED, false));
        c.addView(text("שליטה מלאה: קודים, רשימות, מפקחים נוספים", 14, MUTED, false));
        root.addView(c);
        LinearLayout add = card();
        add.addView(text("מפקחים נוספים מצטרפים עם קוד מהמפקח הראשי, בהגדרות הכלליות. "
            + "אחרי פדיון הקוד נוצר להם אוטומטית מסמך שיתוף עם המכשירים.", 14, MUTED, false));
        root.addView(add);
        // Real sub-supervisor list from Firestore supervisors/ (cached).
        android.content.SharedPreferences sp =
            getSharedPreferences("shmira_supervisors", MODE_PRIVATE);
        long fetched = sp.getLong("fetched", 0);
        if (Invite.MAIN_EMAIL.equalsIgnoreCase(Fb.email(this))
                && System.currentTimeMillis() - fetched > 60000L) {
            sp.edit().putLong("fetched", System.currentTimeMillis()).apply();
            Fs.queryEquals(this, "supervisors", "main", Fb.email(this),
                new Fs.DocsCallback() {
                    public void done(java.util.List<JSONObject> docs) {
                        org.json.JSONArray arr = new org.json.JSONArray();
                        for (JSONObject d : docs) arr.put(d);
                        getSharedPreferences("shmira_supervisors", MODE_PRIVATE)
                            .edit().putString("list", arr.toString()).apply();
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if ("supervisors".equals(currentTab)) buildUi();
                            }
                        });
                    }
                });
        }
        try {
            org.json.JSONArray sups = new org.json.JSONArray(
                sp.getString("list", "[]"));
            for (int i = 0; i < sups.length(); i++) {
                JSONObject sup = sups.optJSONObject(i);
                if (sup == null) continue;
                LinearLayout sc = card();
                sc.addView(text("👮 " + sup.optString("email",
                    sup.optString("_doc_id")), 17, INK, true));
                org.json.JSONArray devs = sup.optJSONArray("devices");
                sc.addView(text("מפקח תחתיי • "
                    + (devs == null ? 0 : devs.length())
                    + " מכשירים משותפים • סטטוס: "
                    + sup.optString("status", "active"), 14, MUTED, false));
                root.addView(sc);
            }
            if (sups.length() == 0) {
                LinearLayout none = card();
                none.addView(text("אין עדיין מפקחים תחתיי פעילים.", 14, MUTED, false));
                root.addView(none);
            }
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    private void buildNotifications(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("🔔 כל ההתראות", 20, INK, true));
        c.addView(text("בקשות פתיחת אפליקציות, בעיות חיבור, אישורי הרשמה של משתמשים חדשים וכל התראה שנשלחה", 14, MUTED, false));
        org.json.JSONArray a = Store.notifications(this);
        if (a.length() == 0) c.addView(text("אין התראות עדיין", 15, MUTED, false));
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US);
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String icon = "request".equals(o.optString("kind")) ? "✉️"
                : "connection".equals(o.optString("kind")) ? "📡"
                : "registration".equals(o.optString("kind")) ? "👤"
                : "install".equals(o.optString("kind")) ? "⚠️" : "🔔";
            LinearLayout row = card();
            row.addView(text(icon + " " + o.optString("title"), 16, INK, true));
            if (o.optString("text").length() > 0) row.addView(text(o.optString("text"), 14, MUTED, false));
            row.addView(text(fmt.format(new java.util.Date(o.optLong("ts"))), 12, MUTED, false));
            c.addView(row);
        }
        if (a.length() > 0) {
            Button clear = button("נקה את כל ההתראות", false);
            clear.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { Store.clearNotifications(MainActivity.this); buildUi(); }
            });
            c.addView(clear);
        }
        root.addView(c);
    }

    private void buildGuardianStatus(LinearLayout root) {
        Store.migrateDevices(this);
        if (deviceDetail && Store.devices(this).length() > 0) {
            buildDeviceDetail(root);
            return;
        }
        if (!showDevices) {
            int total = Store.devices(this).length();
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            String[][] tiles = {
                {"📱", String.valueOf(total), "מפוקחים", "devices"},
                {"👮", "1", "מפקחים", "supervisors"},
                {"✉️", String.valueOf(Store.requests(this).length()), "בקשות", "allrequests"}
            };
            for (final String[] tile : tiles) {
                LinearLayout t = card();
                t.setGravity(Gravity.CENTER_HORIZONTAL);
                t.setPadding(dp(8), dp(14), dp(8), dp(14));
                TextView icon = text(tile[0], 28, INK, false);
                icon.setGravity(Gravity.CENTER);
                t.addView(icon);
                TextView num = text(tile[1], 26,
                    "allrequests".equals(tile[3]) && Store.requests(this).length() > 0
                        ? DANGER : SUCCESS, true);
                num.setGravity(Gravity.CENTER);
                t.addView(num);
                TextView label = text(tile[2], 14, MUTED, false);
                label.setGravity(Gravity.CENTER);
                t.addView(label);
                t.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if ("allrequests".equals(tile[3])) {
                            allRequests = true; deviceDetail = false;
                            currentTab = "requests";
                        } else { allRequests = false; currentTab = tile[3]; }
                        buildUi();
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                row.addView(t, lp);
            }
            root.addView(row);
            buildOtaCard(root);
            return;
        }
        Button homeBtn = button("← חזרה לקטגוריות", false);
        homeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showDevices = false; currentTab = "devices"; buildUi(); }
        });
        root.addView(homeBtn);
        LinearLayout head = card();
        head.addView(text("מכשירים בהגנתי (" + Store.devices(this).length() + ")", 20, INK, true));
        head.addView(text("לחץ על מכשיר כדי לראות ולנהל את ההגדרות שלו.", 15, MUTED, false));
        head.addView(input("חיפוש לפי שם, טלפון או דגם…", "dev_search", "", false));
        Button searchBtn = button("חפש", false);
        searchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { buildUi(); }
        });
        head.addView(searchBtn);
        Button refreshBtn = button("🔄 רענן מכשירים", true);
        refreshBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toast("מרענן מכשירים…");
                Invite.fetchRegistrations(MainActivity.this, new Invite.Callback() {
                    public void done(boolean ok, JSONObject invite, String message) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                GuardService.start(MainActivity.this);
                                buildUi();
                                toast("המכשירים עודכנו ✓");
                            }
                        });
                    }
                });
            }
        });
        head.addView(refreshBtn);
        root.addView(head);
        buildOtaCard(root);
        String devQ = inputValue("dev_search").toLowerCase();

        JSONArray devs = Store.devices(this);
        for (int i = 0; i < devs.length(); i++) {
            final JSONObject d = devs.optJSONObject(i);
            if (d == null) continue;
            final String code = d.optString("code");
            String hay = (Store.deviceDisplayName(this, code) + " "
                + Store.devicePhone(this, code) + " " + d.optString("name") + " "
                + d.optString("username") + " " + d.optString("status")).toLowerCase();
            if (devQ.length() > 0 && !hay.contains(devQ)) continue;
            LinearLayout c = card();
            c.addView(text("📱 " + Store.deviceDisplayName(this, code), 20, INK, true));
            c.addView(text("👤 " + (d.optString("username").length() > 0
                    ? d.optString("username") : "מייל לא התקבל עדיין"), 14, MUTED, false));
            c.addView(text("🆔 מזהה מכשיר: " + (d.optString("device_id").length() > 0
                    ? d.optString("device_id") : "לא התקבל עדיין"), 13, MUTED, false));
            if (Store.devicePhone(this, code).length() > 0) {
                c.addView(text("☎ " + Store.devicePhone(this, code)
                    + (d.optString("name").length() > 0
                        && !d.optString("name").equals(Store.deviceDisplayName(this, code))
                        ? "  •  " + d.optString("name") : ""), 15, MUTED, false));
            }
            String st = d.optString("status");
            boolean testDev = isTestDevice(d);
            c.addView(text(testDev
                    ? "🧪 בדיקה מקומית — בלי Google, לא מחובר לשרת"
                    : lastSeenText(d.optLong("last"), d.optLong("fail"))
                        + (st.length() > 0 ? "\n" + st : ""), 15,
                testDev ? MUTED
                    : deviceConnected(d) ? SUCCESS
                    : d.optLong("fail") > d.optLong("last") ? DANGER : MUTED, false));
            int pending = 0;
            JSONArray reqs = Store.requests(this);
            for (int j = 0; j < reqs.length(); j++) {
                if (code.equals(reqs.optJSONObject(j).optString("code"))) pending++;
            }
            if (pending > 0) c.addView(text("✉️ " + pending + " בקשות ממתינות", 15, WARN, true));
            long reg = d.optLong("registered"), exp = d.optLong("expires");
            if (reg > 0 || exp > 0) {
                java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd/MM/yyyy");
                String line = reg > 0 ? "נרשם: " + fmt.format(new java.util.Date(reg * 1000)) : "";
                if (exp > 0) {
                    long left = (exp - System.currentTimeMillis() / 1000) / 86400;
                    line += (line.length() > 0 ? "  •  " : "") + "תוקף עד " +
                            fmt.format(new java.util.Date(exp * 1000)) +
                            (left >= 0 ? " (נותרו " + left + " ימים)" : " (פג!)");
                } else if (reg > 0) {
                    line += "  •  ללא הגבלת זמן";
                }
                c.addView(text("🗓 " + line, 14, exp > 0 && exp < System.currentTimeMillis() / 1000 ? DANGER : MUTED, false));
            }
            Button open = button("פתח את המכשיר", true);
            open.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Store.setActiveCode(MainActivity.this, code);
                    deviceDetail = true;
                    currentTab = "status";
                    GuardService.start(MainActivity.this);
                    buildUi();
                }
            });
            c.addView(open);
            root.addView(c);
        }

        LinearLayout add = card();
        add.addView(text("הוסף מכשיר מוגן", 19, INK, true));
        add.addView(text("הזן את קוד החיבור שמופיע בטלפון המוגן.", 15, MUTED, false));
        add.addView(input("למשל ABCD-EFGH-JKLM-NPQR", "code_in", "", false));
        Button connect = button("חבר מכשיר", true);
        connect.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final String code = Store.normalizeCode(inputValue("code_in"));
                if (code.replace("-", "").length() < 12) {
                    toast("הזן קוד חיבור מלא מהמכשיר המוגן");
                    return;
                }
                final String nameIn = inputValue("dev_name_in");
                final String phoneIn = inputValue("dev_phone_in");
                toast("בודק שהמכשיר קיים ועונה…");
                new Thread(new Runnable() {
                    public void run() {
                        long sinceSec = System.currentTimeMillis() / 1000L - 5;
                        JSONObject found = null;
                        long since12h0 = System.currentTimeMillis() / 1000L - 12 * 3600L;
                        for (JSONObject msg : Net.poll(MainActivity.this, code, since12h0)) {
                            if (!Store.ROLE_PROTECTED.equals(msg.optString("from"))) continue;
                            String type = msg.optString("type");
                            if ("announce".equals(type) || "status".equals(type)) {
                                if (found == null || msg.optLong("ts") > found.optLong("ts")) {
                                    found = msg;
                                }
                            }
                        }
                        for (int i = 0; i < 6 && found == null; i++) {
                            GuardService.sendPing(MainActivity.this, code);
                            Net.publishTo(MainActivity.this, code,
                                Net.base(MainActivity.this, "sync_request"));
                            try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
                            for (JSONObject msg : Net.poll(MainActivity.this, code, sinceSec)) {
                                if (!Store.ROLE_PROTECTED.equals(msg.optString("from"))) continue;
                                String type = msg.optString("type");
                                if ("pong".equals(type) || "status".equals(type)
                                        || "announce".equals(type)
                                        || "ping".equals(type)) {
                                    found = msg;
                                    break;
                                }
                            }
                        }
                        if (found == null) {
                            // Device registered recently but not answering live right
                            // now (no protection/accessibility yet, app closed):
                            // accept its registration announcement from the last 12h.
                            long since12h = System.currentTimeMillis() / 1000L - 12 * 3600L;
                            for (JSONObject msg : Net.poll(MainActivity.this, code, since12h)) {
                                if (!Store.ROLE_PROTECTED.equals(msg.optString("from"))) continue;
                                String type = msg.optString("type");
                                if ("announce".equals(type) || "status".equals(type)) {
                                    if (found == null
                                            || msg.optLong("ts") > found.optLong("ts")) {
                                        found = msg;
                                    }
                                }
                            }
                        }
                        final JSONObject deviceMsg = found;
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (deviceMsg == null) {
                                    new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("המכשיר לא נמצא ✗")
                                        .setMessage("שום מכשיר לא ענה לקוד הזה.\n"
                                            + "בדוק שהקוד הועתק נכון מהטלפון המוגן, "
                                            + "ושהמשתמש שם נוצר והאפליקציה נפתחה לפחות פעם אחת.")
                                        .setPositiveButton("אישור", null)
                                        .show();
                                    return;
                                }
                                String owner = deviceMsg.optString("owner");
                                String phone = deviceMsg.optString("phone");
                                if (owner.length() == 0) owner = nameIn;
                                if (phone.length() == 0) phone = phoneIn;
                                Store.addDevice(MainActivity.this, code, owner, phone);
                                Store.updateDeviceUsername(MainActivity.this, code,
                                    deviceMsg.optString("username"));
                                Store.updateDevice(MainActivity.this, code,
                                    deviceMsg.optString("device"), "");
                                Store.setActiveCode(MainActivity.this, code);
                                GuardService.start(MainActivity.this);
                                savedInputs.put("code_in", "");
                                savedInputs.put("dev_name_in", "");
                                savedInputs.put("dev_phone_in", "");
                                Store.log(MainActivity.this, "מכשיר אומת וחובר: " + owner);
                                new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("המכשיר חובר ✓")
                                    .setMessage((owner.length() > 0 ? owner : "המכשיר")
                                        + (phone.length() > 0 ? "  •  " + phone : "")
                                        + " ענה ואומת, ונוסף לרשימה.")
                                    .setPositiveButton("אישור", null)
                                    .show();
                                buildUi();
                            }
                        });
                    }
                }).start();
            }
        });
        add.addView(connect);
        root.addView(add);
    }

    private void buildDeviceDetail(LinearLayout root) {
        final String code = Store.activeCode(this);
        JSONObject d = Store.device(this, code);
        boolean connected = deviceConnected(d);
        String st = d == null ? "" : d.optString("status");
        LinearLayout status = card();
        status.addView(text("📱 " + Store.deviceDisplayName(this, code), 24, INK, true));
        boolean testDev = isTestDevice(d);
        status.addView(text(testDev ? "🧪 בדיקה מקומית"
                : connected ? "🟢 מחובר" : "🔴 לא מחובר", 17,
            testDev ? MUTED : connected ? SUCCESS : DANGER, true));
        status.addView(text(testDev
                ? "משתמש בדיקה בלי Google — לא מחובר לשרת, בדיקת חיבור לא חלה"
                : lastSeenText(d == null ? 0 : d.optLong("last"),
                    d == null ? 0 : d.optLong("fail")), 14, MUTED, false));
        if (st.length() > 0) {
            String[] parts = st.split(" • ");
            for (int i = 1; i < parts.length; i++) {
                String part = parts[i].trim();
                String icon = part.startsWith("הגנה") ? "🛡️ "
                    : part.startsWith("נגישות") ? "♿ "
                    : part.startsWith("גרסה") ? "🔢 " : "• ";
                int color = part.contains("כבויה") ? WARN : INK;
                status.addView(text(icon + part, 16, color, false));
            }
        } else {
            status.addView(text("ממתין לעדכון מהמכשיר…", 15, MUTED, false));
        }
        Button check = button("🔄 בדוק חיבור וסנכרן הכל", true);
        check.setMinHeight(dp(56));
        check.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { verifyDeviceConnection(code); }
        });
        status.addView(check);
        root.addView(status);
        int pending = 0;
        JSONArray reqs = Store.requests(this);
        for (int i = 0; i < reqs.length(); i++)
            if (code.equals(reqs.optJSONObject(i).optString("code"))) pending++;
        String[][] cats = {
            {"requests", "✉️", "בקשות אישור",
                pending > 0 ? pending + " בקשות ממתינות לאישור" : "אין בקשות ממתינות"},
            {"apps", "📱", "אפליקציות", "פתוחות וחסומות במכשיר זה"},
            {"settings", "⚙️", "הגדרות מכשיר", "מנוי, קוד ניהול והסרת מכשיר"},
            {"actions", "🛡️", "פעולות הגנה", "הפעלה, כיבוי ופתיחה זמנית"}
        };
        for (final String[] cat : cats) {
            LinearLayout rowCard = card();
            rowCard.setOrientation(LinearLayout.HORIZONTAL);
            rowCard.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            rowCard.setGravity(Gravity.CENTER_VERTICAL);
            TextView icon = text(cat[1], 30, INK, false);
            icon.setGravity(Gravity.CENTER);
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(56),
                ViewGroup.LayoutParams.WRAP_CONTENT));
            rowCard.addView(icon);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            texts.addView(text(cat[2], 19, INK, true));
            texts.addView(text(cat[3], 14, MUTED, false));
            rowCard.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView arrow = text("‹", 30, MUTED, true);
            arrow.setGravity(Gravity.CENTER);
            rowCard.addView(arrow, new LinearLayout.LayoutParams(dp(36),
                ViewGroup.LayoutParams.WRAP_CONTENT));
            rowCard.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { currentTab = cat[0]; buildUi(); }
            });
            root.addView(rowCard);
        }
        Button back = button("← חזרה לכל המכשירים", false);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                deviceDetail = false; currentTab = "supervised"; buildUi();
            }
        });
        root.addView(back);
    }

    private void verifyDeviceConnection(final String code) {
        if (isTestDevice(Store.device(this, code))) {
            new AlertDialog.Builder(this)
                .setTitle("🧪 בדיקה מקומית")
                .setMessage("זה משתמש בדיקה בלי Google, ולכן הוא לא מחובר לשרת "
                    + "ולא עונה לבדיקות חיבור. זה תקין — לבדיקה מלאה התחבר "
                    + "במכשיר הבדיקה עם Google כמו משתמש רגיל.")
                .setPositiveButton("אישור", null)
                .show();
            return;
        }
                final long sentAt = System.currentTimeMillis();
                GuardService.sendPing(MainActivity.this, code);
                Net.publishTo(MainActivity.this, code,
                    Net.base(MainActivity.this, "sync_request"));
                toast("בודק חיבור ומסנכרן אפליקציות וסטטוס…");
                new Thread(new Runnable() {
                    public void run() {
                        boolean answered = false;
                        for (int i = 0; i < 30 && !answered; i++) {
                            try { Thread.sleep(500); } catch (InterruptedException e) { return; }
                            if (i == 6 || i == 14) {
                                GuardService.sendPing(MainActivity.this, code);
                                Net.publishTo(MainActivity.this, code,
                                    Net.base(MainActivity.this, "sync_request"));
                            }
                            JSONObject dev = Store.device(MainActivity.this, code);
                            if (dev != null && dev.optLong("last") >= sentAt) answered = true;
                        }
                        final boolean ok = answered;
                        if (!ok) Store.markDeviceCheckFailed(MainActivity.this, code);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                JSONObject dev = Store.device(MainActivity.this, code);
                                String st = dev == null ? "" : dev.optString("status");
                                new AlertDialog.Builder(MainActivity.this)
                                    .setTitle(ok ? "המכשיר מחובר ✓" : "המכשיר לא ענה ✗")
                                    .setMessage(ok
                                        ? Store.deviceDisplayName(MainActivity.this, code)
                                            + " ענה לבדיקת החיבור עכשיו."
                                            + (st.length() > 0 ? "\n" + st : "")
                                        : Store.deviceDisplayName(MainActivity.this, code)
                                            + " לא ענה תוך 15 שניות. בדוק: קוד החיבור נכון? "
                                            + "האפליקציה מעודכנת ופתוחה בטלפון המוגן? "
                                            + "ההגנה דולקת שם ויש אינטרנט?")
                                    .setPositiveButton("אישור", null)
                                    .show();
                                buildUi();
                            }
                        });
                    }
                }).start();
    }

    private String appLabelFor(String pkg) {
        for (Catalog.Item it : Catalog.all(this))
            if (pkg.equals(it.pkg)) return it.name;
        JSONArray devs = Store.devices(this);
        for (int i = 0; i < devs.length(); i++) {
            JSONArray known = Store.knownApps(this, devs.optJSONObject(i).optString("code"));
            for (int j = 0; j < known.length(); j++) {
                JSONObject o = known.optJSONObject(j);
                if (o != null && pkg.equals(o.optString("p"))) return o.optString("l", pkg);
            }
        }
        return pkg;
    }


    // ---- approve-for-all -> kosher store catalog ----
    private String categoryForApp(String pkg, String label) {
        Catalog.Item known = Catalog.find(pkg);
        if (known != null) return known.category;
        String t = (pkg + " " + (label == null ? "" : label)).toLowerCase();
        // BEGIN GENERATED CATEGORY RULES (data/registry.json)
        if (containsAny(t, "torah", "siddur", "tehilim", " tehillim", "daf", "gemara", "mishna", "zmanim", "chabad", "hidabroot", "sefaria", "kolhalashon", "beinenu", "tfilon", "תורה", "סידור", "תהילים", "גמרא", "משנה", "זמני", "חב״ד", "חבד", "הידברות", "שליש גן עדן", "גן עדן"))
            return "תורה ויהדות";
        if (containsAny(t, "bank", "leumi", "hapoalim", "discount", "mizrahi", "mercantile", "yahav", "pagi", "fibi", "בנק", "אשראי", "תשלום"))
            return "בנקים";
        if (containsAny(t, "clalit", "maccabi", "meuhedet", "leumit", "health", "כללית", "מכבי", "מאוחדת", "לאומית", "בריאות", "מד״א"))
            return "בריאות";
        if (containsAny(t, "waze", "moovit", "egged", "rail", "train", "gett", "pango", "cello", "ravkav", "rav-pass", "תחבורה", "רכבת", "אגד", "מונית", "חניה", "ניווט"))
            return "ניווט ותחבורה";
        if (containsAny(t, "gov", "mygov", "post", "ממשלה", "דואר", "עירייה"))
            return "ממשלה ושירותים";
        if (containsAny(t, "whatsapp", "gmail", "mail", "zoom", "meet", "teams", "הודעות", "דואר אלקטרוני", "שיחות"))
            return "תקשורת";
        if (containsAny(t, "shop", "store", "market", "wolt", "קניות", "סופר", "משלוח"))
            return "קניות";
        // END GENERATED CATEGORY RULES
        return "אושר לכולם";
    }
    private boolean containsAny(String t, String... keys) {
        for (String k : keys) if (t.contains(k)) return true;
        return false;
    }
    private String cleanAppLabel(String pkg, String label) {
        String name = label == null ? "" : label.trim();
        name = name.replaceFirst("^התקנה מהחנות:\\s*", "")
                   .replaceFirst("^אישור אתר:\\s*", "");
        if (name.length() == 0 || name.equals(pkg)) name = appLabelFor(pkg);
        return name;
    }
    /** Upsert into catalog_extra so every protected store shows the app
     *  in its category with name/icon and a Play install link. */
    private void upsertCatalogExtra(JSONObject cfg, String pkg, String label)
            throws Exception {
        if (pkg == null || pkg.length() == 0 || pkg.startsWith("site:")) return;
        if (Store.basicAllowed(pkg) || Store.alwaysAllowed(this, pkg)) return;
        String name = cleanAppLabel(pkg, label);
        org.json.JSONArray extra = cfg.optJSONArray("catalog_extra");
        if (extra == null) extra = new org.json.JSONArray();
        org.json.JSONArray out = new org.json.JSONArray();
        for (int i = 0; i < extra.length(); i++) {
            JSONObject o = extra.optJSONObject(i);
            if (o != null && !pkg.equals(o.optString("pkg"))) out.put(o);
        }
        JSONObject item = new JSONObject();
        item.put("name", name);
        item.put("pkg", pkg);
        item.put("category", categoryForApp(pkg, name));
        item.put("desc", "אושר לכולם • להתקנה מ־Google Play");
        item.put("icon", "📱");
        item.put("play_url",
            "https://play.google.com/store/apps/details?id=" + pkg);
        item.put("source", "approved_all");
        out.put(item);
        cfg.put("catalog_extra", out);
    }
    private void removeCatalogExtraApproved(JSONObject cfg, String pkg)
            throws Exception {
        org.json.JSONArray extra = cfg.optJSONArray("catalog_extra");
        if (extra == null) return;
        org.json.JSONArray out = new org.json.JSONArray();
        for (int i = 0; i < extra.length(); i++) {
            JSONObject o = extra.optJSONObject(i);
            if (o == null) continue;
            if (pkg.equals(o.optString("pkg"))
                    && "approved_all".equals(o.optString("source"))) continue;
            out.put(o);
        }
        cfg.put("catalog_extra", out);
    }
    private void sortStoreItems(java.util.List<Catalog.Item> items) {
        // BEGIN GENERATED CATEGORY ORDER (data/registry.json)
        final String[] order = {
            "תקשורת", "ניווט ותחבורה", "בנקים", "ביטוח ופנסיה",
            "בריאות", "ממשלה ושירותים", "בית ותקשורת", "תורה ויהדות",
            "כלים", "קניות", "עבודה ועסקים", "לימודים",
            "נדל״ן ודיור", "בעלי מקצוע", "תיירות", "נוסף ידנית",
            "אושר לכולם"};
        // END GENERATED CATEGORY ORDER
        java.util.Collections.sort(items, new java.util.Comparator<Catalog.Item>() {
            public int compare(Catalog.Item a, Catalog.Item b) {
                int ia = order.length, ib = order.length;
                for (int i = 0; i < order.length; i++) {
                    if (order[i].equals(a.category)) ia = i;
                    if (order[i].equals(b.category)) ib = i;
                }
                if (ia != ib) return ia - ib;
                int c = a.category.compareTo(b.category);
                if (c != 0) return c;
                return a.name.compareTo(b.name);
            }
        });
    }

    private void editList(final String key, final String pkg, final boolean add) {
        if (pkg.length() == 0) { toast("מלא שם חבילה"); return; }
        new Thread(new Runnable() { public void run() {
            try {
                JSONObject cfg = Store.globalConfig(MainActivity.this);
                org.json.JSONArray arr = cfg.optJSONArray(key);
                org.json.JSONArray out = new org.json.JSONArray();
                boolean found = false;
                if (arr != null) for (int i = 0; i < arr.length(); i++) {
                    String p = arr.optString(i);
                    if (p.equals(pkg)) { found = true; if (!add) continue; }
                    out.put(p);
                }
                if (add && !found) out.put(pkg);
                cfg.put(key, out);
                if ("whitelist_apps".equals(key)) {
                    if (add) upsertCatalogExtra(cfg, pkg, appLabelFor(pkg));
                    else removeCatalogExtraApproved(cfg, pkg);
                }
                Store.saveGlobalConfig(MainActivity.this, cfg.toString());
                Net.publishGlobalConfig(MainActivity.this, cfg);
            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
            runOnUiThread(new Runnable() { public void run() {
                android.content.SharedPreferences sp = getSharedPreferences("shmira_lists", MODE_PRIVATE);
                java.util.Set<String> removed = new java.util.HashSet<String>(
                    sp.getStringSet("removed", new java.util.HashSet<String>()));
                if (add) removed.remove(key + ":" + pkg); else removed.add(key + ":" + pkg);
                sp.edit().putStringSet("removed", removed).apply();
                toast(add ? "נוסף ✓" : "הוסר ✓"); buildUi();
            }});
        }}).start();
    }



    private void buildSitesPage(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("🌐 אתרים מותרים בדפדפן הכשר", 18, INK, true));
        c.addView(text("הוספה או הסרה מתעדכנת לכל המכשירים מיד.", 14, MUTED, false));
        c.addView(input("דומיין, למשל example.co.il", "site_domain", "", false));
        Button add = button("➕ הוסף אתר מותר", true);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String d = inputValue("site_domain").trim().toLowerCase()
                    .replaceFirst("^https?://", "").replaceFirst("^www\\.", "")
                    .split("/")[0];
                if (d.length() > 0) editList("allowed_sites", d, true);
            }
        });
        c.addView(add);
        root.addView(c);
        org.json.JSONArray extra = Store.config(this).optJSONArray("allowed_sites");
        if (extra != null && extra.length() > 0) {
            LinearLayout added = card();
            added.addView(text("✅ אתרים שאושרו/נוספו", 16, SUCCESS, true));
            for (int i = 0; i < extra.length(); i++) {
                final String d = extra.optString(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                TextView t = text(d, 15, INK, false);
                t.setPadding(dp(8), dp(10), dp(8), dp(10));
                TextView del = text("🗑", 18, DANGER, false);
                del.setPadding(dp(10), dp(8), dp(10), dp(8));
                del.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { editList("allowed_sites", d, false); }
                });
                row.addView(t, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(del);
                added.addView(row);
            }
            root.addView(added);
        }
        for (String[] cat : SITE_CATEGORIES) {
            LinearLayout cc = card();
            cc.addView(text(cat[0], 16, PRIMARY, true));
            for (int i = 1; i < cat.length; i++) {
                String[] parts = cat[i].split("\\|");
                cc.addView(text("• " + parts[1] + "  (" + parts[0] + ")", 14, INK, false));
            }
            root.addView(cc);
        }
    }
    private void buildGuardianStore(LinearLayout root) {
        root.addView(text("🏪 חנות אפליקציות — ניהול לכולם", 20, INK, true));
        root.addView(text("לחיצה על אפליקציה פותחת עריכה: פתח לכולם / חסום לכולם / הסר מהרשימות.", 14, MUTED, false));
        if (editItem != null) { buildAppEdit(root, editItem); return; }
        LinearLayout topBtns = new LinearLayout(this);
        topBtns.setOrientation(LinearLayout.HORIZONTAL);
        topBtns.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Button addBtn = button("➕ הוספת אפליקציה", "add".equals(storeView));
        addBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { storeView = "add".equals(storeView) ? "all" : "add"; buildUi(); }
        });
        topBtns.addView(addBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button blockedBtn = button("⛔ חסומות ונחסמו בעבר", "blocked".equals(storeView));
        blockedBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { storeView = "blocked".equals(storeView) ? "all" : "blocked"; buildUi(); }
        });
        topBtns.addView(blockedBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(topBtns);
        Button sitesBtn = button("🌐 אתרים מותרים בדפדפן — עריכה", "sites".equals(storeView));
        sitesBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { storeView = "sites".equals(storeView) ? "all" : "sites"; buildUi(); }
        });
        root.addView(sitesBtn);
        if ("sites".equals(storeView)) { buildSitesPage(root); return; }
        if ("add".equals(storeView)) {
            LinearLayout add = card();
            add.addView(text("הוספת אפליקציה לפי שם חבילה", 16, INK, true));
            add.addView(input("שם חבילה, למשל com.whatsapp", "list_pkg", "", false));
            Button addWhite = button("🌍 פתח לכולם", true);
            addWhite.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editList("whitelist_apps", inputValue("list_pkg").trim(), true); }
            });
            add.addView(addWhite);
            Button addBlack = button("⛔ חסום לכולם", false);
            addBlack.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editList("blacklist_apps", inputValue("list_pkg").trim(), true); }
            });
            add.addView(addBlack);
            root.addView(add);
            return;
        }
        if ("blocked".equals(storeView)) { buildBlockedPage(root); return; }
        final EditText search = input("🔍 חיפוש בחנות…", "gstore_search", "", false);
        root.addView(search);
        java.util.Set<String> seen = new java.util.HashSet<String>();
        java.util.List<Catalog.Item> items = new java.util.ArrayList<Catalog.Item>();
        for (Catalog.Item it : Catalog.all(this)) if (seen.add(it.pkg)) items.add(it);
        for (String key : new String[]{"whitelist_apps","blacklist_apps"}) {
            org.json.JSONArray a = Store.config(this).optJSONArray(key);
            if (a == null) continue;
            for (int i = 0; i < a.length(); i++) {
                String pkg = a.optString(i);
                if (pkg.length() > 0 && seen.add(pkg))
                    items.add(new Catalog.Item(appLabelFor(pkg), pkg, "נוסף ידנית", pkg, "📱"));
            }
        }
        sortStoreItems(items);
        final java.util.List<View> headers = new java.util.ArrayList<View>();
        final java.util.List<LinearLayout> rows = new java.util.ArrayList<LinearLayout>();
        final java.util.Map<String, View> headersByCat =
            new java.util.HashMap<String, View>();
        root.addView(categoryChipBar(storeCategories(items), headersByCat, search));
        addStoreGrid(root, items, true, headers, rows, headersByCat);
        TextView empty = text("לא נמצאו אפליקציות בחיפוש הזה", 14, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, dp(18), 0, dp(18));
        empty.setVisibility(View.GONE);
        root.addView(empty);
        attachStoreSearch(search, headers, rows, empty);
    }

    private View guardianStoreTile(final Catalog.Item item) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setBackground(tileBackground());
        tile.setPadding(dp(4), dp(8), dp(4), dp(6));
        tile.setMinimumHeight(dp(112));
        tile.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        tile.setLayoutParams(lp);
        tile.setTag(item.name + " " + item.pkg + " " + item.category);
        ImageView icon = new ImageView(this);
        int iconSize = dp(48);
        icon.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
        boolean iconSet = false;
        try {
            icon.setImageDrawable(getPackageManager().getApplicationIcon(item.pkg));
            iconSet = true;
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        if (!iconSet) {
            int resId = getResources().getIdentifier(
                Catalog.iconResName(item.pkg), "drawable", getPackageName());
            if (resId != 0) { icon.setImageResource(resId); iconSet = true; }
        }
        if (iconSet) tile.addView(icon);
        else tile.addView(text(item.icon, 34, INK, false));
        TextView name = text(item.name, 13, INK, true);
        name.setGravity(Gravity.CENTER); name.setMaxLines(2);
        name.setMinLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, dp(5), 0, 0);
        tile.addView(name);
        String status; int color;
        if (Store.blacklisted(this, item.pkg)) { status = "⛔ חסום"; color = DANGER; }
        else if (Store.whitelisted(this, item.pkg)) { status = "🌍 פתוח"; color = SUCCESS; }
        else if (Store.basicAllowed(item.pkg)) { status = "✓ בסיסי"; color = SUCCESS; }
        else { status = "🔒 באישור"; color = WARN; }
        if (isStoreFavorite(item.pkg)) status = "⭐ " + status;
        TextView st = text(status, 11, color, true);
        st.setGravity(Gravity.CENTER); st.setSingleLine(true);
        st.setPadding(0, dp(2), 0, 0);
        tile.addView(st);
        tile.setContentDescription(item.name + ", " + status + ", " + item.pkg);
        tile.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editItem = item; buildUi(); }
        });
        tile.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                String[] opts = {"עריכת האפליקציה",
                    isStoreFavorite(item.pkg) ? "הסר מהגישה המהירה" : "⭐ הוסף לגישה מהירה",
                    "▶️ ראה ב־Google Play"};
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle(item.name)
                    .setItems(opts, new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) {
                            if (w == 0) { editItem = item; buildUi(); }
                            else if (w == 1) toggleStoreFavorite(item);
                            else openPlayPage(item);
                        }
                    })
                    .show();
                return true;
            }
        });
        return tile;
    }


    private void buildAppEdit(LinearLayout root, final Catalog.Item item) {
        LinearLayout c = card();
        Button back = button("← חזרה לחנות", false);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editItem = null; buildUi(); }
        });
        c.addView(back);
        ImageView icon = new ImageView(this);
        int sz = dp(84);
        icon.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        boolean iconSet = false;
        try { icon.setImageDrawable(getPackageManager().getApplicationIcon(item.pkg)); iconSet = true; }
        catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        if (!iconSet) {
            int resId = getResources().getIdentifier(Catalog.iconResName(item.pkg), "drawable", getPackageName());
            if (resId != 0) { icon.setImageResource(resId); iconSet = true; }
        }
        if (iconSet) c.addView(icon); else c.addView(text(item.icon, 56, INK, false));
        c.addView(text(item.name, 22, INK, true));
        c.addView(text("📦 " + item.pkg, 14, MUTED, false));
        c.addView(text("קטגוריה: " + item.category, 14, MUTED, false));
        String status = Store.blacklisted(this, item.pkg) ? "⛔ חסום לכולם"
            : Store.whitelisted(this, item.pkg) ? "🌍 פתוח לכולם"
            : Store.basicAllowed(item.pkg) ? "⭐ בסיסי — פתוח" : "🔒 סגור — באישור";
        c.addView(text("סטטוס נוכחי: " + status, 16, INK, true));
        Button open = button("🌍 פתח לכולם", true);
        open.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editList("whitelist_apps", item.pkg, true); }
        });
        c.addView(open);
        Button block = button("⛔ חסום לכולם", false);
        block.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editList("blacklist_apps", item.pkg, true); }
        });
        c.addView(block);
        Button remove = button("🗑 הסר מהרשימות (חזרה לברירת מחדל)", false);
        remove.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                editList("whitelist_apps", item.pkg, false);
                editList("blacklist_apps", item.pkg, false);
            }
        });
        c.addView(remove);
        root.addView(c);
    }

    private void buildBlockedPage(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("⛔ אפליקציות חסומות עכשיו", 18, DANGER, true));
        org.json.JSONArray black = Store.config(this).optJSONArray("blacklist_apps");
        if (black == null || black.length() == 0)
            c.addView(text("אין אפליקציות חסומות", 14, MUTED, false));
        else for (int i = 0; i < black.length(); i++) {
            final String pkg = black.optString(i);
            Button row = button("⛔ " + appLabelFor(pkg) + "\n📦 " + pkg + "\nלחץ לעריכה", false);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    editItem = new Catalog.Item(appLabelFor(pkg), pkg, "חסומות", pkg, "📱");
                    storeView = "all"; buildUi();
                }
            });
            c.addView(row);
        }
        c.addView(text("🕘 נחסמו בעבר והוסרו", 18, INK, true));
        java.util.Set<String> removedSet = getSharedPreferences("shmira_lists", MODE_PRIVATE)
            .getStringSet("removed", new java.util.HashSet<String>());
        boolean any = false;
        for (String r : removedSet) if (r.startsWith("blacklist_apps:")) {
            any = true;
            final String pkg = r.substring(15);
            Button row = button("🕘 " + appLabelFor(pkg) + "\n📦 " + pkg + "\nלחץ לחסימה מחדש", false);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editList("blacklist_apps", pkg, true); }
            });
            c.addView(row);
        }
        if (!any) c.addView(text("אין אפליקציות שנחסמו בעבר", 14, MUTED, false));
        root.addView(c);
    }

    private void buildListsCard(LinearLayout root) {
        LinearLayout c = card();
        c.addView(input("חיפוש אפליקציה לפי שם או חבילה…", "list_search", "", false));
        Button searchLists = button("חפש", false);
        searchLists.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { buildUi(); }
        });
        c.addView(searchLists);
        final String q = inputValue("list_search").trim().toLowerCase();
        c.addView(text("🌍 רשימה לבנה — פתוח לכולם", 18, SUCCESS, true));
        org.json.JSONArray white = Store.config(this).optJSONArray("whitelist_apps");
        if (white == null || white.length() == 0)
            c.addView(text("אין אפליקציות ברשימה הלבנה", 14, MUTED, false));
        else for (int i = 0; i < white.length(); i++) {
            final String pkg = white.optString(i);
            if (q.length() > 0 && !appLabelFor(pkg).toLowerCase().contains(q)
                    && !pkg.toLowerCase().contains(q)) continue;
            Button row = button("🌍 " + appLabelFor(pkg) + "\n📦 " + pkg + "\nלחץ להסרה", false);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editList("whitelist_apps", pkg, false); }
            });
            c.addView(row);
        }
        java.util.Set<String> removedSet = getSharedPreferences("shmira_lists", MODE_PRIVATE)
            .getStringSet("removed", new java.util.HashSet<String>());
        for (String r : removedSet) if (r.startsWith("whitelist_apps:")) {
            final String pkg = r.substring(15);
            Button restore = button("🗑 הוסר: " + appLabelFor(pkg) + "\n📦 " + pkg + "\nלחץ להחזרה", false);
            restore.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editList("whitelist_apps", pkg, true); }
            });
            c.addView(restore);
        }
        c.addView(text("⛔ רשימה שחורה — חסום לכולם", 18, DANGER, true));
        org.json.JSONArray black = Store.config(this).optJSONArray("blacklist_apps");
        if (black == null || black.length() == 0)
            c.addView(text("אין אפליקציות ברשימה השחורה", 14, MUTED, false));
        else for (int i = 0; i < black.length(); i++) {
            final String pkg = black.optString(i);
            if (q.length() > 0 && !appLabelFor(pkg).toLowerCase().contains(q)
                    && !pkg.toLowerCase().contains(q)) continue;
            Button row = button("⛔ " + appLabelFor(pkg) + "\n📦 " + pkg + "\nלחץ להסרה", false);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editList("blacklist_apps", pkg, false); }
            });
            c.addView(row);
        }
        for (String r : removedSet) if (r.startsWith("blacklist_apps:")) {
            final String pkg = r.substring(15);
            Button restore = button("🗑 הוסר: " + appLabelFor(pkg) + "\n📦 " + pkg + "\nלחץ להחזרה", false);
            restore.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editList("blacklist_apps", pkg, true); }
            });
            c.addView(restore);
        }
        c.addView(input("שם חבילה להוספה, למשל com.whatsapp", "list_pkg", "", false));
        Button addWhite = button("➕ הוסף לרשימה הלבנה", true);
        addWhite.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editList("whitelist_apps", inputValue("list_pkg").trim(), true); }
        });
        c.addView(addWhite);
        Button addBlack = button("➕ הוסף לרשימה השחורה", false);
        addBlack.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { editList("blacklist_apps", inputValue("list_pkg").trim(), true); }
        });
        c.addView(addBlack);
        root.addView(c);
    }

    private void buildGeneralSettings(LinearLayout root) {
        LinearLayout head = card();
        head.addView(text("הגדרות כלליות", 19, INK, true));
        head.addView(text(Store.myName(this) + "  •  " + Store.myPhone(this), 15, MUTED, false));
        head.addView(text("הגדרות של מכשיר ספציפי מופיעות רק אחרי בחירת המכשיר מהרשימה.", 15, MUTED, false));
        root.addView(head);
        buildAccountCard(root);
        buildUpdateCheckCard(root);
        if (Invite.MAIN_EMAIL.equalsIgnoreCase(Fb.email(this))) {
            LinearLayout ota = card();
            ota.addView(text("⬆️ שלח עדכון אפליקציה לכולם", 19, INK, true));
            ota.addView(text("העדכון יופיע כהתראה וכרטיסייה בכל המכשירים.", 14, MUTED, false));
            ota.addView(input("מספר גרסה חדש, למשל 3.12", "ota_ver", "", false));
            ota.addView(input("קישור הורדה ל־APK", "ota_url", "", false));
            ota.addView(input("מה חדש בגרסה", "ota_notes", "", false));
            ota.addView(input("גיבוב SHA-256 של ה־APK (חובה לאימות)", "ota_sha", "", false));
            Button pub = button("פרסם עדכון לכל המכשירים", true);
            pub.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    final String ver = inputValue("ota_ver").trim();
                    final String url = inputValue("ota_url").trim();
                    final String notes = inputValue("ota_notes").trim();
                    final String sha = inputValue("ota_sha").trim().toLowerCase();
                    if (ver.length() == 0 || !url.startsWith("http")) {
                        toast("מלא גרסה וקישור תקין"); return;
                    }
                    if (!sha.matches("[0-9a-f]{64}")) {
                        toast("חובה גיבוב SHA-256 תקין של 64 תווים"); return;
                    }
                    showLoading("מפרסם עדכון לכולם…");
                    new Thread(new Runnable() {
                        public void run() {
                            boolean ok = false;
                            try {
                                JSONObject cfg = Store.globalConfig(MainActivity.this);
                                cfg.put("ota_version", ver);
                                cfg.put("ota_url", url);
                                cfg.put("ota_notes", notes);
                                cfg.put("ota_sha256", sha);
                                Store.saveGlobalConfig(MainActivity.this, cfg.toString());
                                Net.publishGlobalConfig(MainActivity.this, cfg);
                                ok = true;
                            } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                            final boolean done = ok;
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    hideLoading();
                                    toast(done ? "העדכון פורסם לכל המכשירים ✓" : "הפרסום נכשל — בדוק אינטרנט");
                                }
                            });
                        }
                    }).start();
                }
            });
            ota.addView(pub);
            root.addView(ota);
        }
        buildSupportCard(root);
        buildReset(root);
        buildLog(root);
    }

    private void showRenewDialog() {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("קוד חידוש מהמפקח הראשי");
        new AlertDialog.Builder(this)
                .setTitle("נגמר זמן ההגנה")
                .setMessage("תקופת ההגנה שלך הסתיימה. הזן קוד חדש מהמפקח הראשי כדי לחדש את ההגנה.")
                .setView(input)
                .setCancelable(true)
                .setPositiveButton("חדש הגנה", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        final String code = input.getText().toString().trim();
                        if (code.length() < 6) { toast("הזן קוד חידוש"); showRenewDialog(); return; }
                        Invite.verify(MainActivity.this, code, new Invite.Callback() {
                            public void done(final boolean ok, final JSONObject invite, final String message) {
                                runOnUiThread(new Runnable() {
                                    public void run() {
                                        if (!ok) { toast(message); showRenewDialog(); return; }
                                        if (!"user".equals(invite.optString("kind"))) {
                                            toast("זה לא קוד משתמש"); showRenewDialog(); return;
                                        }
                                        Invite.setSubscription(MainActivity.this, invite.optInt("days", 0));
                                        Invite.consume(MainActivity.this, code);
                                        Invite.publishRegistration(MainActivity.this);
                                        toast("ההגנה חודשה ✓");
                                        buildUi();
                                    }
                                });
                            }
                        });
                    }
                }).show();
    }

    private void createInviteCode(final String kind) {
        if ("user".equals(kind)) {
            // BEGIN GENERATED SUBSCRIPTION DURATIONS (data/registry.json)
            final String[] labels = {"שבוע (7 ימים)", "חודש (30 יום)", "3 חודשים (90 יום)", "שנה (365 יום)", "ללא הגבלה"};
            final int[] daysArr = {7, 30, 90, 365, 0};
            // END GENERATED SUBSCRIPTION DURATIONS
            new AlertDialog.Builder(this)
                    .setTitle("לכמה זמן המשתמש יעבוד?")
                    .setItems(labels, new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) {
                            createInviteCodeDays(kind, daysArr[w], labels[w]);
                        }
                    }).show();
            return;
        }
        createInviteCodeDays(kind, 0, "");
    }

    private void createInviteCodeDays(final String kind, final int days, final String daysLabel) {
        final String code = Invite.newCode();
        showLoading("יוצר קוד…");
        Invite.publish(this, kind, code, days, new Invite.Callback() {
            public void done(final boolean ok, JSONObject invite, final String message) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!ok) { toast(message); return; }
                        final String label = "supervisor".equals(kind)
                                ? "קוד למפקח חדש" : "קוד חיבור למשתמש חדש";
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(label)
                                .setMessage(code + (daysLabel.length() > 0 ? "\nמשך: " + daysLabel : "") + "\n\nשלח את הקוד למי שצריך. הוא נכנס עם חשבון Google שלו ומזין את הקוד.")
                                .setPositiveButton("העתק", new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d, int w) {
                                        android.content.ClipboardManager cm =
                                                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                        cm.setPrimaryClip(android.content.ClipData.newPlainText("code", code));
                                        toast("הקוד הועתק");
                                    }
                                })
                                .setNeutralButton("שתף", new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d, int w) {
                                        Intent share = new Intent(Intent.ACTION_SEND);
                                        share.setType("text/plain");
                                        share.putExtra(Intent.EXTRA_TEXT,
                                                label + " לאפליקציית שמירה: " + code);
                                        startActivity(Intent.createChooser(share, "שלח קוד"));
                                    }
                                })
                                .setNegativeButton("סגור", null).show();
                    }
                });
            }
        });
    }

    private void buildAccountCard(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("החשבון שלי", 19, INK, true));
        boolean isMain = Invite.MAIN_EMAIL.equalsIgnoreCase(Fb.email(this));
        c.addView(text("שם משתמש: " + Fb.email(this)
            + (isMain ? "  •  מפקח ראשי 👑" : "  •  מפקח"), 16, INK, false));
        c.addView(text("המכשירים והבקשות מסונכרנים מהשרת המאובטח לחשבון Google הזה.", 14, MUTED, false));
        if (isMain) {
            Button addSup = button("➕ הוסף מפקח תחתיי — צור קוד", true);
            addSup.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { createInviteCode("supervisor"); }
            });
            c.addView(addSup);
            Button addUser = button("🔑 צור קוד חיבור למשתמש חדש", false);
            addUser.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { createInviteCode("user"); }
            });
            c.addView(addUser);
            c.addView(text("מפקח תחתיי: נכנס עם Google שלו, מזין את הקוד, ומקבל את המכשירים המשותפים בשליטה מוגבלת (לא יכול ליצור קודים). משתמש חדש: חייב קוד חיבור כדי להפעיל את האפליקציה.", 13, MUTED, false));
        }
        Button syncNow = button("סנכרן עכשיו", false);
        syncNow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                GuardService.pollFirestoreNow();
                Invite.fetchRegistrations(MainActivity.this, new Invite.Callback() {
                    public void done(boolean ok, JSONObject invite, String message) {
                        runOnUiThread(new Runnable() {
                            public void run() { toast("סונכרן מהשרת"); buildUi(); }
                        });
                    }
                });
            }
        });
        c.addView(syncNow);
        Button logout = button("יציאה מהחשבון", false);
        logout.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Fb.signOut(MainActivity.this);
                try {
                    GoogleSignIn.getClient(MainActivity.this,
                        new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                            .requestEmail().build()).signOut();
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                entryRole = Store.ROLE_GUARDIAN;
                deviceDetail = false;
                buildUi();
            }
        });
        c.addView(logout);
        root.addView(c);
    }

    private void buildGuardianSettings(LinearLayout root) {
        if (deviceDetail) {
            Button backBtn = button("← חזרה למכשיר", false);
            backBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { currentTab = "status"; buildUi(); }
            });
            root.addView(backBtn);
        }
        LinearLayout head = card();
        head.addView(text("הגדרות: " + Store.deviceDisplayName(this, Store.activeCode(this)), 19, INK, true));
        head.addView(text("קוד הניהול והפעולות כאן חלים על המכשיר שנבחר ברשימה.", 15, MUTED, false));
        final String active = Store.activeCode(this);
        Button remove = button("הסר מכשיר זה מהרשימה", false);
        remove.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
              confirmDestructive("הסרת מכשיר",
                "להסיר את המכשיר מהרשימה? לא תוכל לנהל אותו עד שיירשם מחדש.",
                new Runnable() { public void run() {
                Store.removeDevice(MainActivity.this, active);
                deviceDetail = false;
                currentTab = "status";
                GuardService.start(MainActivity.this);
                toast("המכשיר הוסר מהרשימה");
                buildUi();
                } });
            }
        });
        head.addView(remove);
        Button deleteCustomer = button("🗑 מחיקת לקוח וכל נתוניו מהשרת", false);
        deleteCustomer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!Invite.MAIN_EMAIL.equalsIgnoreCase(Fb.email(MainActivity.this))) {
                    toast("רק המפקח הראשי יכול למחוק לקוח מהשרת");
                    return;
                }
                confirmDestructive("מחיקת לקוח",
                    "למחוק את הלקוח וכל נתוניו מהשרת? בקשות, אירועים, פקודות ומסמך המכשיר יימחקו לצמיתות. אי אפשר לשחזר.",
                    new Runnable() { public void run() {
                        String email = "";
                        JSONArray devs = Store.devices(MainActivity.this);
                        for (int i = 0; i < devs.length(); i++) {
                            JSONObject d = devs.optJSONObject(i);
                            if (d != null && active.equals(d.optString("code")))
                                email = d.optString("username");
                        }
                        toast("מוחק מהשרת…");
                        Fs.deleteCustomerData(MainActivity.this, active, email,
                            new Fs.DeleteCallback() {
                                public void done(final int deleted,
                                                 final boolean deviceGone) {
                                    runOnUiThread(new Runnable() {
                                        public void run() {
                                            if (deviceGone) {
                                                Store.removeDevice(
                                                    MainActivity.this, active);
                                                deviceDetail = false;
                                                currentTab = "status";
                                            }
                                            Store.log(MainActivity.this,
                                                "מחיקת לקוח מהשרת: " + deleted
                                                + " מסמכים, מכשיר "
                                                + (deviceGone ? "נמחק" : "לא נמחק"));
                                            toast(deviceGone
                                                ? "הלקוח ונתוניו נמחקו מהשרת ✓"
                                                : "המחיקה נכשלה — בדוק חיבור ונסה שוב");
                                            buildUi();
                                        }
                                    });
                                }
                            });
                    } });
            }
        });
        head.addView(deleteCustomer);
        root.addView(head);
        buildSubscriptionCalendar(root, active);
        buildPinCard(root);
    }


    private void buildSubscriptionCalendar(LinearLayout root, final String code) {
        LinearLayout c = card();
        c.addView(text("🗓 מנוי — יומן סיום", 19, INK, true));
        long exp = 0, reg = 0;
        JSONArray devs = Store.devices(this);
        for (int i = 0; i < devs.length(); i++) {
            JSONObject d = devs.optJSONObject(i);
            if (d != null && code.equals(d.optString("code"))) {
                exp = d.optLong("expires"); reg = d.optLong("registered");
            }
        }
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd/MM/yyyy");
        c.addView(text(exp > 0 ? "המנוי מסתיים ב־" + fmt.format(new java.util.Date(exp * 1000))
            : "ללא הגבלת זמן", 15, exp > 0 ? WARN : SUCCESS, true));
        c.addView(text("לחץ על יום ביומן כדי לקבוע אותו כתאריך סיום המנוי. היום המסומן הוא סיום המנוי הנוכחי.", 14, MUTED, false));
        final java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.add(java.util.Calendar.MONTH, calOffset);
        cal.set(java.util.Calendar.DAY_OF_MONTH, 1);
        String[] months = {"ינואר","פברואר","מרץ","אפריל","מאי","יוני","יולי","אוגוסט","ספטמבר","אוקטובר","נובמבר","דצמבר"};
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Button prev = button("‹ חודש קודם", false);
        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { calOffset--; buildUi(); }
        });
        navRow.addView(prev, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView title = text(months[cal.get(java.util.Calendar.MONTH)] + " " + cal.get(java.util.Calendar.YEAR), 17, INK, true);
        title.setGravity(Gravity.CENTER);
        navRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button next = button("חודש הבא ›", false);
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { calOffset++; buildUi(); }
        });
        navRow.addView(next, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(navRow);
        String[] dow = {"א","ב","ג","ד","ה","ו","ש"};
        LinearLayout dowRow = new LinearLayout(this);
        dowRow.setOrientation(LinearLayout.HORIZONTAL);
        dowRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (String dName : dow) {
            TextView t = text(dName, 14, MUTED, true);
            t.setGravity(Gravity.CENTER);
            dowRow.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        c.addView(dowRow);
        int firstDow = cal.get(java.util.Calendar.DAY_OF_WEEK) - 1;
        int daysInMonth = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
        int year = cal.get(java.util.Calendar.YEAR);
        int month = cal.get(java.util.Calendar.MONTH);
        LinearLayout week = null;
        int cell = 0;
        for (int day = 1; day <= daysInMonth; day++) {
            if (week == null || cell % 7 == 0) {
                week = new LinearLayout(this);
                week.setOrientation(LinearLayout.HORIZONTAL);
                week.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                c.addView(week);
                if (day == 1) for (int i = 0; i < firstDow; i++) {
                    week.addView(new View(this), new LinearLayout.LayoutParams(0, dp(44), 1f));
                    cell++;
                }
            }
            final int dDay = day;
            java.util.Calendar dayCal = java.util.Calendar.getInstance();
            dayCal.set(year, month, day, 23, 59, 59);
            boolean isExpiry = exp > 0 && Math.abs(dayCal.getTimeInMillis() / 1000 - exp) < 86400;
            Button dayBtn = button(isExpiry ? "⭐" + day : String.valueOf(day), isExpiry);
            dayBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    java.util.Calendar dc = java.util.Calendar.getInstance();
                    dc.set(year, month, dDay, 23, 59, 59);
                    long newExp = dc.getTimeInMillis() / 1000;
                    long regNow = System.currentTimeMillis() / 1000;
                    Store.setDeviceSubscription(MainActivity.this, code, regNow, newExp);
                    try {
                        JSONObject o = Net.base(MainActivity.this, "set_expiry");
                        o.put("expires", newExp);
                        Net.publishTo(MainActivity.this, code, o);
                        JSONObject srv = new JSONObject();
                        srv.put("expires", newExp);
                        srv.put("registered", regNow);
                        Fs.updateDoc(MainActivity.this, "devices",
                            Store.normalizeCode(code), srv);
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    Store.addNotification(MainActivity.this, "alert", "מנוי עודכן",
                        Store.deviceDisplayName(MainActivity.this, code) + " עד " +
                        new java.text.SimpleDateFormat("dd/MM/yyyy").format(dc.getTime()));
                    toast("סיום המנוי נקבע ✓");
                    buildUi();
                }
            });
            week.addView(dayBtn, new LinearLayout.LayoutParams(0, dp(48), 1f));
            cell++;
        }
        Button unlimited = button("ללא הגבלת זמן", false);
        unlimited.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Store.setDeviceSubscription(MainActivity.this, code,
                    System.currentTimeMillis() / 1000, 0);
                try {
                    JSONObject o = Net.base(MainActivity.this, "set_expiry");
                    o.put("expires", 0);
                    Net.publishTo(MainActivity.this, code, o);
                    JSONObject srv = new JSONObject();
                    srv.put("expires", 0);
                    Fs.updateDoc(MainActivity.this, "devices",
                        Store.normalizeCode(code), srv);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                toast("המנוי ללא הגבלת זמן ✓");
                buildUi();
            }
        });
        c.addView(unlimited);
        root.addView(c);
    }

    private void buildRequests(LinearLayout root) {
        if (allRequests && !deviceDetail) {
            Button backBtn = button("← חזרה לדף הבית", false);
            backBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    allRequests = false; focusReqId = ""; currentTab = "status"; buildUi();
                }
            });
            root.addView(backBtn);
        }
        if (deviceDetail) {
            Button backBtn = button("← חזרה למכשיר", false);
            backBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { currentTab = "status"; buildUi(); }
            });
            root.addView(backBtn);
        }
        JSONArray allReqs = Store.requests(this);
        JSONArray reqs = new JSONArray();
        // Request opened from a notification goes first.
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < allReqs.length(); i++) {
                JSONObject r = allReqs.optJSONObject(i);
                if (r == null || !(allRequests
                        || Store.activeCode(this).equals(r.optString("code")))) continue;
                boolean focused = focusReqId.length() > 0
                    && focusReqId.equals(r.optString("id"));
                if ((pass == 0) == focused) reqs.put(r);
            }
        }
        LinearLayout c = card();
        c.addView(text((allRequests ? "כל הבקשות הפתוחות"
                : "בקשות: " + Store.deviceDisplayName(this, Store.activeCode(this)))
            + " (" + reqs.length() + ")", 19, INK, true));
        if (reqs.length() == 0) {
            c.addView(text("אין בקשות ממתינות. כשמישהו ינסה לפתוח אפליקציה חסומה ויבקש אישור — זה יופיע כאן ובהתראה.", 15, MUTED, false));
        }
        for (int i = 0; i < reqs.length(); i++) {
            final JSONObject req = reqs.optJSONObject(i);
            if (req == null) continue;
            final String reqId = req.optString("id");
            final String pkg = req.optString("pkg");
            final String label = req.optString("label");
            final String reqCode = req.optString("code", Store.activeCode(this));
            boolean focused = focusReqId.length() > 0 && focusReqId.equals(reqId);
            c.addView(text((focused ? "🔔 " : "") + label + "  •  "
                + req.optString("device"), 17, focused ? PRIMARY : INK, true));
            String entered = req.optString("entered_code");
            boolean codeOk = req.optBoolean("code_ok");
            boolean codeVerified = req.optBoolean("code_verified");
            if (entered.length() > 0) {
                c.addView(text("קוד בקשה שהוזן: " + entered
                    + (!codeVerified ? "  (טרם אומת מול המכשיר)"
                        : codeOk ? "  ✓ נכון" : "  ✗ שגוי!"),
                    15, codeOk && codeVerified ? SUCCESS : DANGER, true));
            }

            String reason = req.optString("reason");
            if (reason.length() > 0)
                c.addView(text("סיבה: " + reason, 15, MUTED, false));
            // View-only link: app -> Google Play page, site -> the site itself.
            // Opening it never approves anything.
            if (pkg.startsWith("site:")) {
                final String host = pkg.substring(5).trim().toLowerCase();
                if (host.matches("[a-z0-9.-]+\\.[a-z]{2,}")) {
                    Button bView = button("🌐 פתח את האתר: " + host, false);
                    bView.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) {
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://" + host)));
                            } catch (Exception e) {
                                toast("אין דפדפן לפתיחת האתר");
                            }
                        }
                    });
                    c.addView(bView);
                }
            } else if (pkg.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")) {
                Button bView = button("▶️ ראה ב־Google Play: " + pkg, false);
                bView.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        try {
                            Intent play = new Intent(Intent.ACTION_VIEW,
                                android.net.Uri.parse("market://details?id=" + pkg));
                            play.setPackage("com.android.vending");
                            startActivity(play);
                        } catch (Exception e) {
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW,
                                    android.net.Uri.parse(
                                        "https://play.google.com/store/apps/details?id=" + pkg)));
                            } catch (Exception e2) {
                                toast("אין Google Play או דפדפן במכשיר");
                            }
                        }
                    }
                });
                c.addView(bView);
            }

            if (pkg.length() == 0) {
                Button bOk = button("אשר", true);
                bOk.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        try {
                            JSONObject o = Net.base(MainActivity.this, "deny");
                            o.put("req_id", reqId);
                            o.put("label", label);
                            o.put("approved", true);
                            Net.publishTo(MainActivity.this, reqCode, o);
                        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                        Store.removeRequest(MainActivity.this, reqId);
                        Store.log(MainActivity.this, "אישרתי בקשה: " + label);
                        buildUi();
                    }
                });
                c.addView(bOk);
            }
            Button b15 = button("פתח ל־15 דקות", true);
            b15.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { approveTemp(reqCode, reqId, pkg, label, 15); }
            });
            if (pkg.length() > 0) c.addView(b15);
            Button b60 = button("פתח לשעה", false);
            b60.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { approveTemp(reqCode, reqId, pkg, label, 60); }
            });
            if (pkg.length() > 0) c.addView(b60);
            Button bPerm = button("אשר קבוע", false);
            bPerm.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    sendCommandTo(reqCode, "set_app", pkg, true, 0);
                    Store.removeRequest(MainActivity.this, reqId);
                    Store.log(MainActivity.this, "אושר קבוע: " + label);
                    buildUi();
                }
            });
            if (pkg.length() > 0) c.addView(bPerm);
            Button bAll = button("🌍 אשר לכולם — רשימה לבנה (כל המכשירים, גם עתידיים)", true);
            bAll.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { approveWhitelist(reqId, pkg, label); }
            });
            if (pkg.length() > 0) c.addView(bAll);
            Button bDeny = button("דחה", false);
            bDeny.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        JSONObject o = Net.base(MainActivity.this, "deny");
                        o.put("req_id", reqId);
                        o.put("pkg", pkg);
                        o.put("label", label);
                        Net.publishTo(MainActivity.this, reqCode, o);
                    } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                    Store.removeRequest(MainActivity.this, reqId);
                    Store.log(MainActivity.this, "נדחתה בקשה: " + label);
                    buildUi();
                }
            });
            c.addView(bDeny);
        }
        root.addView(c);
    }

    private void approveWhitelist(String reqId, final String pkg, String label) {
        // 1) approve on every existing device now
        JSONArray devs = Store.devices(this);
        for (int i = 0; i < devs.length(); i++) {
            JSONObject d = devs.optJSONObject(i);
            if (d != null && d.optString("code").length() > 0) {
                sendCommandTo(d.optString("code"), "set_app", pkg, true, 0);
            }
        }
        // 2) add to global whitelist so future devices get it too
        try {
                    JSONObject cfg = Store.globalConfig(MainActivity.this);
                    String key = pkg.startsWith("site:") ? "allowed_sites" : "whitelist_apps";
                    String value = pkg.startsWith("site:")
                        ? pkg.substring(5).replaceFirst("^www\\.", "") : pkg;
                    JSONArray white = cfg.optJSONArray(key);
                    if (white == null) white = new JSONArray();
                    boolean exists = false;
                    for (int i = 0; i < white.length(); i++) {
                        if (value.equals(white.optString(i))) exists = true;
                    }
                    if (!exists) white.put(value);
                    cfg.put(key, white);
                    if ("whitelist_apps".equals(key))
                        upsertCatalogExtra(cfg, value, label);
                    Store.saveGlobalConfig(MainActivity.this, cfg.toString());
                    Net.publishGlobalConfig(MainActivity.this, cfg);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        Store.removeRequest(this, reqId);
        Store.log(this, "אושר לכולם (רשימה לבנה): " + label);
        toast("אושר לכל המכשירים ✓");
        buildUi();
    }

    private void approveTemp(String code, String reqId, String pkg, String label, int minutes) {
        sendCommandTo(code, "temp_app", pkg, true, minutes);
        Store.removeRequest(this, reqId);
        Store.log(this, "נפתח ל־" + minutes + " דקות: " + label);
        buildUi();
    }

    private void sendCommand(String type, String pkg, boolean allow, int minutes) {
        sendCommandTo(Store.activeCode(this), type, pkg, allow, minutes);
    }

    private void sendCommandTo(String code, String type, String pkg, boolean allow, int minutes) {
        try {
            JSONObject o = Net.base(this, type);
            if (pkg != null) o.put("pkg", pkg);
            o.put("allow", allow);
            o.put("minutes", minutes);
            Net.publishTo(this, code, o);
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
    }

    private void buildGuardianActions(LinearLayout root) {
        if (deviceDetail) {
            Button backBtn = button("← חזרה למכשיר", false);
            backBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { currentTab = "status"; buildUi(); }
            });
            root.addView(backBtn);
        }
        LinearLayout c = card();
        c.addView(text("פעולות מרחוק", 19, INK, true));

        Button refresh = button("רענן רשימת אפליקציות ומצב", false);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Net.publish(MainActivity.this, Net.base(MainActivity.this, "sync_request"));
                Store.log(MainActivity.this, "ביקשתי עדכון מהמכשיר המוגן"); toast("מבקש עדכון מהמכשיר…");
            }
        });
        c.addView(refresh);

        Button tempAll = button("פתח הכול ל־15 דקות", true);
        tempAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sendCommand("temp_all", null, true, 15); toast("נשלח: פתיחה ל־15 דקות ✓");
                Store.log(MainActivity.this, "פתחתי הכול ל־15 דקות");
            }
        });
        c.addView(tempAll);

        Button openCustom = button("⏱ פתח הכול לזמן שאבחר", false);
        openCustom.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final EditText mins = new EditText(MainActivity.this);
                mins.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                mins.setHint("כמה? למשל 2");
                final android.widget.Spinner unit = new android.widget.Spinner(MainActivity.this);
                unit.setAdapter(new android.widget.ArrayAdapter<String>(MainActivity.this,
                    android.R.layout.simple_spinner_dropdown_item,
                    new String[]{"דקות", "שעות", "ימים", "שבועות"}));
                LinearLayout box = new LinearLayout(MainActivity.this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(dp(20), dp(10), dp(20), dp(10));
                box.addView(mins);
                box.addView(unit);
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle("פתיחה זמנית — זמן מותאם")
                    .setView(box)
                    .setPositiveButton("פתח", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            int n = 0;
                            try { n = Integer.parseInt(mins.getText().toString().trim()); }
                            catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                            if (n <= 0) { toast("הזן מספר"); return; }
                            int mult = unit.getSelectedItemPosition() == 1 ? 60
                                : unit.getSelectedItemPosition() == 2 ? 1440
                                : unit.getSelectedItemPosition() == 3 ? 10080 : 1;
                            int m = n * mult;
                            sendCommand("temp_all", null, true, m);
                            toast("נשלח: פתיחה ל־" + n + " " + unit.getSelectedItem());
                        }
                    })
                    .setNegativeButton("ביטול", null)
                    .show();
            }
        });
        c.addView(openCustom);

        Button cancelTemp = button("בטל פתיחה זמנית — החזר הגנה", false);
        cancelTemp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sendCommand("temp_all", null, true, 0); toast("נשלח: ביטול פתיחה זמנית ✓");
                Store.log(MainActivity.this, "ביטלתי פתיחה זמנית");
            }
        });
        c.addView(cancelTemp);

        Button protOn = button("הדלק הגנה מרחוק", false);
        protOn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    JSONObject o = Net.base(MainActivity.this, "protection");
                    o.put("on", true);
                    Net.publish(MainActivity.this, o);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                Store.log(MainActivity.this, "הדלקתי הגנה מרחוק"); toast("נשלח: הדלקת הגנה ✓");
            }
        });
        c.addView(protOn);

        Button protOff = button("כבה הגנה מרחוק", false);
        protOff.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
              confirmDestructive("כיבוי הגנה מרחוק",
                "לכבות את ההגנה במכשיר המוגן? כל האפליקציות ייפתחו.",
                new Runnable() { public void run() {
                try {
                    JSONObject o = Net.base(MainActivity.this, "protection");
                    o.put("on", false);
                    Net.publish(MainActivity.this, o);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                Store.log(MainActivity.this, "כיביתי הגנה מרחוק"); toast("נשלח: כיבוי הגנה ✓");
                } });
            }
        });
        c.addView(protOff);

        Button lock = button("נעל את המכשיר עכשיו", false);
        lock.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmDestructive("נעילת מכשיר",
                    "לנעול את המכשיר המוגן עכשיו?",
                    new Runnable() { public void run() {
                        Net.publish(MainActivity.this, Net.base(MainActivity.this, "lock"));
                        Store.log(MainActivity.this, "שלחתי פקודת נעילה");
                        toast("נשלח: נעילה ✓");
                    } });
            }
        });
        c.addView(lock);

        Button adminRemoval = button("אישור כיבוי הגנה מהסרה במכשיר המוגן", false);
        adminRemoval.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmDestructive("אישור כיבוי הגנה מהסרה",
                    "לאשר כיבוי של הגנה מהסרה? אחר כך יהיה אפשר להסיר את שמירה מהמכשיר המוגן.",
                    new Runnable() { public void run() {
                        Net.publish(MainActivity.this,
                            Net.base(MainActivity.this, "admin_removal"));
                        Store.log(MainActivity.this,
                            "אישרתי כיבוי הגנה מהסרה מרחוק");
                        toast("נשלח: אישור כיבוי הגנה מהסרה ✓");
                    } });
            }
        });
        c.addView(adminRemoval);

        root.addView(c);
    }

    private void buildPinCard(LinearLayout root) {
        LinearLayout c = card();
        c.addView(text("קוד ניהול", 19, INK, true));
        c.addView(text("קוד ניהול: בלי הקוד הזה אי אפשר לכבות הגנה או לשנות אפליקציות מאושרות מהטלפון המוגן עצמו.", 14, MUTED, false));
        c.addView(input("קוד ניהול חדש (4–8 ספרות)", "pin_in", "", true));
        Button setPin = button("קבע קוד ניהול במכשיר המוגן", false);
        setPin.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String pin = inputValue("pin_in");
                if (pin.length() < 4) { toast("בחר קוד של לפחות 4 ספרות"); return; }
                try {
                    JSONObject o = Net.base(MainActivity.this, "set_pin");
                    o.put("pin", pin);
                    Net.publish(MainActivity.this, o);
                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                savedInputs.put("pin_in", "");
                Store.log(MainActivity.this, "שלחתי קוד ניהול חדש למכשיר המוגן");
                toast("הקוד נשלח. שמור אותו אצלך — בלעדיו אי אפשר לשנות הגדרות מהטלפון המוגן");
            }
        });
        c.addView(setPin);
        root.addView(c);
    }

    private static long lastAppsSync = 0;
    private void buildGuardianApps(LinearLayout root) {
        if (deviceDetail) {
            Button backBtn = button("← חזרה למכשיר", false);
            backBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { currentTab = "status"; buildUi(); }
            });
            root.addView(backBtn);
        }
        if (System.currentTimeMillis() - lastAppsSync > 60000) {
            lastAppsSync = System.currentTimeMillis();
            Net.publish(this, Net.base(this, "sync_request"));
        }
        root.addView(text("📱 אפליקציות במכשיר: " + Store.deviceDisplayName(this, Store.activeCode(this)), 20, INK, true));
        LinearLayout toggle = new LinearLayout(this);
        toggle.setOrientation(LinearLayout.HORIZONTAL);
        toggle.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Button storeBtn = button("✅ אפליקציות פתוחות", "open".equals(deviceAppsView));
        storeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { deviceAppsView = "open"; buildUi(); }
        });
        toggle.addView(storeBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button instBtn = button("🔒 אפליקציות חסומות", "blocked".equals(deviceAppsView));
        instBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { deviceAppsView = "blocked"; buildUi(); }
        });
        toggle.addView(instBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(toggle);
        final EditText search = input("🔍 חיפוש אפליקציה…", "search_g2", "", false);
        root.addView(search);
        final java.util.List<View> headers = new java.util.ArrayList<View>();
        final java.util.List<LinearLayout> rows = new java.util.ArrayList<LinearLayout>();
        JSONArray known = Store.knownApps(this, Store.activeCode(this));
        java.util.Map<String, JSONObject> knownMap = new java.util.HashMap<String, JSONObject>();
        for (int i = 0; i < known.length(); i++) {
            JSONObject o = known.optJSONObject(i);
            if (o != null) knownMap.put(o.optString("p"), o);
        }
        if (known.length() == 0) {
            root.addView(text("עוד לא התקבלה רשימת האפליקציות מהמכשיר. ודא שהוא מחובר ונסה שוב בעוד רגע.", 15, MUTED, false));
        }
        String currentCategory = "";
        LinearLayout row = null; int inRow = 0;
        java.util.List<Catalog.Item> items = new java.util.ArrayList<Catalog.Item>();
        for (int i = 0; i < known.length(); i++) {
            JSONObject o = known.optJSONObject(i);
            if (o == null) continue;
            String pkg = o.optString("p");
            boolean isOpen = !Store.blacklisted(this, pkg) && (o.optBoolean("a")
                || Store.whitelisted(this, pkg)
                || ((o.optBoolean("b") || Store.basicAllowed(pkg))));
            if ("open".equals(deviceAppsView) != isOpen) continue;
            items.add(new Catalog.Item(o.optString("l", pkg), pkg,
                "open".equals(deviceAppsView) ? "✅ פתוחות במכשיר" : "🔒 חסומות במכשיר",
                pkg, "📱"));
        }
        if (known.length() > 0 && items.isEmpty())
            root.addView(text("open".equals(deviceAppsView)
                ? "אין אפליקציות פתוחות" : "אין אפליקציות חסומות 🎉", 15, MUTED, false));
        for (final Catalog.Item item : items) {
            if (!item.category.equals(currentCategory)) {
                currentCategory = item.category;
                TextView cat = text(currentCategory, 19, SUCCESS, true);
                cat.setPadding(0, dp(20), 0, dp(4));
                cat.setTag(item.category);
                root.addView(cat); headers.add(cat);
                row = null; inRow = 0;
            }
            if (row == null || inRow == 3) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                row.setTag(item.category);
                root.addView(row); rows.add(row); inRow = 0;
            }
            row.addView(deviceAppTile(item, knownMap.get(item.pkg)));
            inRow++;
        }
        for (LinearLayout r : rows) while (r.getChildCount() < 3) {
            View spacer = new View(this); spacer.setTag("spacer");
            r.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        }
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence cs, int a, int b, int c) {}
            public void onTextChanged(CharSequence cs, int a, int b, int c) {
                String q = cs.toString().trim().toLowerCase();
                for (LinearLayout r : rows) {
                    boolean any = false;
                    for (int i = 0; i < r.getChildCount(); i++) {
                        View tile = r.getChildAt(i);
                        Object tag = tile.getTag();
                        if ("spacer".equals(tag)) { tile.setVisibility(View.VISIBLE); continue; }
                        boolean match = q.length() == 0 || (tag != null && tag.toString().toLowerCase().contains(q));
                        tile.setVisibility(match ? View.VISIBLE : View.GONE);
                        if (match) any = true;
                    }
                    r.setVisibility(any ? View.VISIBLE : View.GONE);
                }
                for (View h : headers) {
                    boolean any = false;
                    for (LinearLayout r : rows)
                        if (h.getTag().equals(r.getTag()) && r.getVisibility() == View.VISIBLE) { any = true; break; }
                    h.setVisibility(any ? View.VISIBLE : View.GONE);
                }
            }
            public void afterTextChanged(Editable e) {}
        });
    }

    private View deviceAppTile(final Catalog.Item item, final JSONObject known) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = rounded(CARD, 16);
        bg.setStroke(dp(1), BORDER);
        tile.setBackground(bg);
        tile.setPadding(dp(8), dp(14), dp(8), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        tile.setLayoutParams(lp);
        tile.setTag(item.name + " " + item.pkg);
        ImageView icon = new ImageView(this);
        int iconSize = dp(62);
        icon.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
        boolean iconSet = false;
        try { icon.setImageDrawable(getPackageManager().getApplicationIcon(item.pkg)); iconSet = true; }
        catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        if (!iconSet) {
            int resId = getResources().getIdentifier(Catalog.iconResName(item.pkg), "drawable", getPackageName());
            if (resId != 0) { icon.setImageResource(resId); iconSet = true; }
        }
        if (iconSet) tile.addView(icon); else tile.addView(text(item.icon, 44, INK, false));
        TextView name = text(item.name, 15, INK, true);
        name.setGravity(Gravity.CENTER); name.setMaxLines(2);
        name.setPadding(0, dp(8), 0, 0);
        tile.addView(name);
        boolean basic = (known != null && known.optBoolean("b")) || Store.basicAllowed(item.pkg);
        String status; int color;
        if (Store.blacklisted(this, item.pkg)) { status = "⛔ חסום לכולם"; color = DANGER; }
        else if (Store.whitelisted(this, item.pkg)) { status = "🌍 פתוח לכולם"; color = SUCCESS; }
        else if (basic) { status = "⭐ בסיסי"; color = SUCCESS; }
        else if (known != null && known.optBoolean("a")) { status = "📱 פתוח למכשיר זה"; color = SUCCESS; }
        else { status = "🔒 חסום"; color = WARN; }
        TextView st = text(status, 13, color, true);
        st.setGravity(Gravity.CENTER); st.setPadding(0, dp(4), 0, 0);
        tile.addView(st);
        tile.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle(item.name + "\n" + item.pkg)
                    .setItems(new CharSequence[]{
                        "📱 פתח למכשיר זה", "🔒 נעל למכשיר זה",
                        "⏱ פתח ל־15 דקות", "⏱ פתח לשעה",
                        "🌍 פתח לכולם", "⛔ חסום לכולם"},
                        new android.content.DialogInterface.OnClickListener() {
                            public void onClick(android.content.DialogInterface d, int w) {
                                boolean nowOpen = w != 1 && w != 5;
                                if (w == 0) { sendCommand("set_app", item.pkg, true, 0); toast("נפתח למכשיר ✓"); }
                                else if (w == 1) { sendCommand("set_app", item.pkg, false, 0); toast("ננעל ✓"); }
                                else if (w == 2) { sendCommand("temp_app", item.pkg, true, 15); toast("פתוח ל־15 דקות ✓"); }
                                else if (w == 3) { sendCommand("temp_app", item.pkg, true, 60); toast("פתוח לשעה ✓"); }
                                else if (w == 4) editList("whitelist_apps", item.pkg, true);
                                else editList("blacklist_apps", item.pkg, true);
                                try {
                                    JSONArray stored = Store.knownApps(MainActivity.this,
                                        Store.activeCode(MainActivity.this));
                                    for (int j = 0; j < stored.length(); j++) {
                                        JSONObject o = stored.optJSONObject(j);
                                        if (o != null && item.pkg.equals(o.optString("p")))
                                            o.put("a", nowOpen);
                                    }
                                    Store.saveKnownApps(MainActivity.this,
                                        Store.activeCode(MainActivity.this), stored);
                                } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
                                deviceAppsView = nowOpen ? "open" : "blocked";
                                buildUi();
                            }
                        })
                    .setNegativeButton("ביטול", null)
                    .show();
            }
        });
        return tile;
    }

    /** Confirmation dialog before destructive actions. */
    private void confirmDestructive(String title, String message,
                                    final Runnable action) {
        new android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("כן, בצע", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    action.run();
                }
            })
            .setNegativeButton("ביטול", null)
            .show();
    }

    private void buildReset(LinearLayout root) {
        LinearLayout c = card();
        Button reset = button("איפוס — התחל מחדש ובחר צד", false);
        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Runnable doReset = new Runnable() {
                    public void run() {
                        GuardService.stop(MainActivity.this);
                        Store.resetAll(MainActivity.this);
                        savedInputs.clear();
                        buildUi();
                    }
                };
                if (Store.ROLE_PROTECTED.equals(Store.role(MainActivity.this))
                        && Store.protectionOn(MainActivity.this)
                        && !Store.hasPin(MainActivity.this)) {
                    toast("ההגנה פעילה — רק המפקח יכול לאפס או לכבות אותה");
                    return;
                }
                final Runnable confirmed = new Runnable() {
                    public void run() {
                        confirmDestructive("איפוס שמירה",
                            "לאפס את האפליקציה ולהתחיל מחדש? ההגדרות והחיבור למכשירים יימחקו מהטלפון הזה.",
                            doReset);
                    }
                };
                if (Store.ROLE_PROTECTED.equals(Store.role(MainActivity.this))) {
                    requirePin(new PinCallback() { public void run() { confirmed.run(); } });
                } else {
                    confirmed.run();
                }
            }
        });
        c.addView(reset);
        root.addView(c);
    }

    private void buildLog(LinearLayout root) {
        String log = Store.logText(this);
        if (log.length() == 0) return;
        LinearLayout c = card();
        c.addView(text("יומן", 17, INK, true));
        c.addView(text(log, 14, MUTED, false));
        root.addView(c);
    }
}
