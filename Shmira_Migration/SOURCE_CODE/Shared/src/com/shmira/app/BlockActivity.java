package com.shmira.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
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
    }

    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        buildUi();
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

        root.addView(text("🛡", 54, Color.parseColor("#0F172A"), false));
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
