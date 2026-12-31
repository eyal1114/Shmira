#!/usr/bin/env bash
# Sync test app from main project + reapply test-only patches, then build.
set -euo pipefail
cd "$(dirname "$0")"
rm -rf ../shmira-test/src ../shmira-test/res ../shmira-test/assets ../shmira-test/libs
cp -r src res assets libs ../shmira-test/
cp proguard-rules.pro ../shmira-test/
cd ../shmira-test
# test identity
cp ../shmira/AndroidManifest.xml AndroidManifest.xml
sed -i 's/package="com.shmira.app"/package="com.shmira.test"/; s/com.shmira.app.fileprovider/com.shmira.test.fileprovider/; s/android:name="\./android:name="com.shmira.app./g' AndroidManifest.xml
sed -i 's/com.shmira.app.fileprovider/com.shmira.test.fileprovider/' src/com/shmira/app/UpdateProvider.java
sed -i 's/com.shmira.app.UPDATE/com.shmira.test.UPDATE/' src/com/shmira/app/Store.java
# version from main build.sh
VER=$(grep -oE 'VERSION_NAME="[^"]*"' ../shmira/build.sh | cut -d'"' -f2)
CODE=$(grep -oE 'VERSION_CODE=[0-9]+' ../shmira/build.sh | grep -oE '[0-9]+')
sed -i -E "s/VERSION_NAME=\"[^\"]*\"/VERSION_NAME=\"$VER\"/; s/VERSION_CODE=[0-9]+/VERSION_CODE=$CODE/" build.sh
# test patches: open as protected, code gen on open, test entry button
python3 - <<'PY'
p='src/com/shmira/app/MainActivity.java'; s=open(p).read()
s=s.replace('private String entryRole = "";','private String entryRole = "protected";',1)
s=s.replace('                Invite.publishRegistration(this);',
'                if (Store.code(this).length() == 0) Store.setCode(this, Store.newCode());\n                Invite.publishRegistration(this);',1)
old='''        c.addView(switchSide);
        return c;
    }


    private LinearLayout accountCard() {'''
new='''        c.addView(switchSide);
        Button testBtn = button("🧪 כניסת בדיקה — בלי Google", false);
        testBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Store.setRole(MainActivity.this, Store.ROLE_PROTECTED);
                Invite.setActivated(MainActivity.this, "user", Invite.MAIN_EMAIL);
                Invite.setSubscription(MainActivity.this, 0);
                if (Store.code(MainActivity.this).length() == 0) Store.setCode(MainActivity.this, Store.newCode());
                getSharedPreferences("shmira", MODE_PRIVATE).edit().putString("my_name", "משתמש בדיקה").apply();
                getSharedPreferences("shmira_fb", MODE_PRIVATE).edit().putString("fb_email", "test@shmira.local").apply();
                Store.setMyPhone(MainActivity.this, "0500000000");
                try { GuardService.start(MainActivity.this); } catch (Exception ignored) {}
                Invite.publishRegistration(MainActivity.this);
                forceEntry = false;
                toast("נכנסת כמשתמש בדיקה");
                buildUi();
            }
        });
        c.addView(testBtn);
        return c;
    }


    private LinearLayout accountCard() {'''
s=s.replace('    private void buildOtaCard(LinearLayout root) {',
'    private void buildOtaCard(LinearLayout root) { if (true) return;',1)
s=s.replace('    private void buildUpdateCheckCard(LinearLayout root) {',
'    private void buildUpdateCheckCard(LinearLayout root) { if (true) return;',1)
assert old in s, "test button anchor missing"
s=s.replace(old,new,1)
open(p,'w').write(s)
print('test patches ok')
PY
bash build.sh
