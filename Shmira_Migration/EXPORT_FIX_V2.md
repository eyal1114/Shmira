# תיקון חבילת הייצוא (v2)

החבילה הראשונה חסרה קבצים הכרחיים לבנייה. נוספו תחת SOURCE_CODE/Android_App/: AndroidManifest.xml, res/, assets/, src/, admin/dashboard/editor.html, README/SPEC/RULES, firebase.json, firestore.rules, google-services.json, libs/, tools/package*.json, ו-build.sh עם סיסמת keystore מוחלפת.

לא נכללו: release.keystore, .git, node_modules, build/. בלי אותו release.keystore, APK חדש ייחתם במפתח אחר ולא יותקן כעדכון מעל האפליקציה הקיימת. להעביר keystore בנפרד ובאופן מאובטח, לא בקישור ציבורי.
