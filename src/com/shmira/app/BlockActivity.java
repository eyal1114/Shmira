package com.shmira.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class BlockActivity extends Activity {
    private String pkg = "";
    private String label = "";

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleIntent(getIntent());
        buildUi();
        pullApprovals();
    }

    protected void onResume() {
        super.onResume();
        pullApprovals();
    }

    /** Pull guardian approvals/commands from Firestore right here, so an
     *  approval sent while offline lands without opening Shmira first.
     *  If this app is now allowed, open it. Retries a few times because
     *  the service may need a moment to start. */
    private boolean pulling = false;
    private boolean opened = false;
    private int pullAttempts = 0;
    private final android.os.Handler pullHandler =
        new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable pullRetry = new Runnable() {
        public void run() { pullApprovals(); }
    };
    private void pullApprovals() {
        if (opened || isFinishing() || pulling || pkg.length() == 0
                || pullAttempts >= 15) return;
        pulling = true;
        pullAttempts++;
        GuardService.pollFirestoreNow(this, new Runnable() {
            public void run() {
                runOnUiThread(new Runnable() {
                    public void run() {
                        pulling = false;
                        if (!opened && !isFinishing()
                                && Store.canOpen(BlockActivity.this, pkg)) {
                            opened = true;
                            pullHandler.removeCallbacks(pullRetry);
                            Toast.makeText(BlockActivity.this,
                                "אושר ✓ פותח את " + label, Toast.LENGTH_LONG).show();
                            try {
                                Intent launch = getPackageManager()
                                    .getLaunchIntentForPackage(pkg);
                                if (launch != null) startActivity(launch);
                            } catch (Exception ignored) {}
                            finish();
                        }
                    }
                });
            }
        });
        // Second attempt shortly after, in case the service was just
        // started or the network came back a moment later.
        pullHandler.removeCallbacks(pullRetry);
        pullHandler.postDelayed(pullRetry, 4000);
    }

    protected void onDestroy() {
        pullHandler.removeCallbacks(pullRetry);
        super.onDestroy();
    }

    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        opened = false;
        pullAttempts = 0;
        buildUi();
        pullApprovals();
    }

    private void handleIntent(Intent i) {
        if (i != null) {
            pkg = i.getStringExtra("pkg") == null ? "" : i.getStringExtra("pkg");
            label = i.getStringExtra("label") == null ? pkg : i.getStringExtra("label");
        }
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(56, 56, 56, 56);
        root.setBackgroundColor(Color.parseColor("#F8FAFC"));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        ImageView logo = new ImageView(this);
        int logoId = getResources().getIdentifier("shmira_logo", "drawable", getPackageName());
        if (logoId != 0) logo.setImageResource(logoId);
        logo.setContentDescription("שמירה");
        int logoPx = (int) (96 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(logoPx, logoPx);
        logoLp.gravity = Gravity.CENTER_HORIZONTAL;
        logo.setLayoutParams(logoLp);
        root.addView(logo);
        root.addView(text(label, 26, Color.parseColor("#0F172A"), true));
        TextView sub = text("האפליקציה הזו לא אושרה במכשיר המוגן.\nאפשר לבקש מהמפקח לפתוח אותה.", 16,
            Color.parseColor("#64748B"), false);
        sub.setPadding(0, 18, 0, 36);
        root.addView(sub);

        Button request = new Button(this);
        request.setText("בקש אישור מהמפקח");
        request.setTextSize(17);
        request.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final android.widget.EditText input = new android.widget.EditText(BlockActivity.this);
                input.setHint("הכנס קוד בקשה");
                input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                new android.app.AlertDialog.Builder(BlockActivity.this)
                    .setTitle("קוד בקשה")
                    .setMessage("כדי לשלוח בקשת אישור צריך להזין את קוד הבקשה שנקבע בהרשמה.")
                    .setView(input)
                    .setPositiveButton("שלח בקשה", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) {
                            String code = input.getText().toString().trim();
                            if (code.length() == 0) {
                                Toast.makeText(BlockActivity.this,
                                    "בלי קוד אי אפשר לשלוח בקשה", Toast.LENGTH_LONG).show();
                                return;
                            }
                            GuardService.sendRequest(BlockActivity.this, pkg, label, code);
                            Toast.makeText(BlockActivity.this, "הבקשה נשלחה למפקח", Toast.LENGTH_LONG).show();
                            goHome();
                        }
                    })
                    .setNegativeButton("ביטול", null)
                    .show();
            }
        });
        root.addView(request);

        Button home = new Button(this);
        home.setText("חזרה למסך הבית");
        home.setTextSize(16);
        home.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goHome(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = 18;
        root.addView(home, lp);

        setContentView(root);
    }

    private void goHome() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_HOME);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        finish();
    }

    public void onBackPressed() { goHome(); }
}
