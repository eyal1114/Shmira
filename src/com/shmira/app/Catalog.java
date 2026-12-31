package com.shmira.app;

import java.util.ArrayList;
import java.util.List;

/** Curated kosher store catalog. Package names verified against Google Play listings. */
public final class Catalog {
    public static class Item {
        public final String name, pkg, category, desc, icon;
        Item(String name, String pkg, String category, String desc, String icon) {
            this.name = name; this.pkg = pkg; this.category = category;
            this.desc = desc; this.icon = icon;
        }
    }

    public static final String PLAY_STORE_PKG = "com.android.vending";

    public static List<Item> all() {
        ArrayList<Item> a = new ArrayList<Item>();
        // BEGIN GENERATED CATALOG ITEMS (data/registry.json)
        a.add(new Item("וואטסאפ", "com.whatsapp", "תקשורת", "הודעות ושיחות", "💬"));
        a.add(new Item("Gmail", "com.google.android.gm", "תקשורת", "דואר אלקטרוני", "✉️"));
        a.add(new Item("Zoom", "us.zoom.videomeetings", "תקשורת", "פגישות וידאו", "🎥"));
        a.add(new Item("Google Meet", "com.google.android.apps.tachyon", "תקשורת", "שיחות וידאו", "📹"));
        a.add(new Item("Waze", "com.waze", "ניווט ותחבורה", "ניווט בנהיגה", "🚗"));
        a.add(new Item("מפות Google", "com.google.android.apps.maps", "ניווט ותחבורה", "מפות וניווט", "🗺️"));
        a.add(new Item("Moovit", "com.tranzmate", "ניווט ותחבורה", "תחבורה ציבורית", "🚌"));
        a.add(new Item("פנגו", "com.unicell.pangoandroid", "ניווט ותחבורה", "חניה ותשלומי דרך", "🅿️"));
        a.add(new Item("Cello", "air.com.cellogroup.Cellopark", "ניווט ותחבורה", "חניה ושירותי דרך", "🅿️"));
        a.add(new Item("רב־פס", "co.hopon.client", "ניווט ותחבורה", "תשלום בתחבורה ציבורית", "🎫"));
        a.add(new Item("רב־קו", "com.pcentra.ravkavonlinemobile", "ניווט ותחבורה", "טעינת רב־קו", "💳"));
        a.add(new Item("Gett", "com.gettaxi.android", "ניווט ותחבורה", "הזמנת מונית", "🚕"));
        a.add(new Item("בנק לאומי", "com.leumi.leumiwallet", "בנקים", "ניהול חשבון", "🏦"));
        a.add(new Item("בנק הפועלים", "com.ideomobile.hapoalim", "בנקים", "ניהול חשבון", "🏦"));
        a.add(new Item("בנק דיסקונט", "com.ideomobile.discount", "בנקים", "ניהול חשבון", "🏦"));
        a.add(new Item("מזרחי טפחות", "com.MizrahiTefahot.nh", "בנקים", "ניהול חשבון", "🏦"));
        a.add(new Item("כללית", "clalit.android", "בריאות", "קופת חולים כללית", "🏥"));
        a.add(new Item("מכבי", "com.ideomobile.maccabi", "בריאות", "מכבי שירותי בריאות", "🏥"));
        a.add(new Item("מאוחדת", "org.meuhedet.android", "בריאות", "קופת חולים מאוחדת", "🏥"));
        a.add(new Item("לאומית", "leumit.mobile", "בריאות", "לאומית שירותי בריאות", "🏥"));
        a.add(new Item("MyGov", "com.govil.mygov", "ממשלה ושירותים", "אזור אישי ממשלתי", "🏛️"));
        a.add(new Item("פיקוד העורף", "com.alert.meserhadash", "ממשלה ושירותים", "התרעות חירום", "🚨"));
        a.add(new Item("Sefaria", "org.sefaria.sefaria", "תורה ויהדות", "ספריית קודש: תנ״ך, משנה, גמרא ועוד", "📖"));
        a.add(new Item("תרגום Google", "com.google.android.apps.translate", "כלים", "תרגום שפות", "🌐"));
        a.add(new Item("Google Drive", "com.google.android.apps.docs", "כלים", "קבצים ומסמכים", "📁"));
        a.add(new Item("יומן Google", "com.google.android.calendar", "כלים", "לוח שנה", "📅"));
        a.add(new Item("שעון", "com.google.android.deskclock", "כלים", "שעון מעורר וטיימר", "⏰"));
        a.add(new Item("מחשבון", "com.google.android.calculator", "כלים", "מחשבון", "🧮"));
        a.add(new Item("תמונות Google", "com.google.android.apps.photos", "כלים", "גלריית תמונות", "🖼️"));
        a.add(new Item("Outlook", "com.microsoft.office.outlook", "תקשורת", "דואר", "✉️"));
        a.add(new Item("Teams", "com.microsoft.teams", "תקשורת", "פגישות", "🎥"));
        a.add(new Item("רכבת ישראל", "com.moblin.israeltrain", "ניווט ותחבורה", "רכבות", "🚆"));
        a.add(new Item("אגד", "com.egged.egg", "ניווט ותחבורה", "אוטובוסים", "🚌"));
        a.add(new Item("Yango", "com.yandex.yango", "ניווט ותחבורה", "מוניות", "🚕"));
        a.add(new Item("אל על", "il.co.elal.mobile", "ניווט ותחבורה", "טיסות", "✈️"));
        a.add(new Item("ישראייר", "co.pushapp.israir", "ניווט ותחבורה", "טיסות", "✈️"));
        a.add(new Item("בנק הבינלאומי", "com.fibi.nativeapp", "בנקים", "חשבון", "🏦"));
        a.add(new Item("בנק ירושלים", "com.bankjerusalem", "בנקים", "חשבון", "🏦"));
        a.add(new Item("Bit", "com.bnhp.payments.paymentsapp", "בנקים", "תשלומים", "💸"));
        a.add(new Item("PayBox", "com.payboxapp", "בנקים", "תשלומים", "💸"));
        a.add(new Item("מקס", "com.ideomobile.leumicard", "בנקים", "כרטיס אשראי", "💳"));
        a.add(new Item("ישראכרט", "com.isracard.hatavot", "בנקים", "כרטיס אשראי", "💳"));
        a.add(new Item("מד״א", "il.org.mda.mymada", "בריאות", "חירום", "🚑"));
        a.add(new Item("דואר ישראל", "com.israelpost.israelpost", "ממשלה ושירותים", "דואר", "📮"));
        a.add(new Item("חברת החשמל", "com.ewavemobile.electriccompany", "ממשלה ושירותים", "חשמל", "⚡"));
        a.add(new Item("בזק", "il.co.bezeq.my", "ממשלה ושירותים", "תקשורת", "📞"));
        a.add(new Item("הידברות", "net.linnovate.hidabroot", "תורה ויהדות", "תוכן תורני", "📖"));
        a.add(new Item("ערוץ 7", "inn.co.il", "תורה ויהדות", "חדשות", "📰"));
        a.add(new Item("כיכר השבת", "kikar.hashabat", "תורה ויהדות", "חדשות חרדיות", "📰"));
        a.add(new Item("בחדרי חרדים", "co.bhol.app", "תורה ויהדות", "חדשות חרדיות", "📰"));
        a.add(new Item("דף יומי", "com.mogy.dafyomi", "תורה ויהדות", "לימוד גמרא", "📖"));
        a.add(new Item("תהילים", "com.tehilim.book", "תורה ויהדות", "תהילים", "📖"));
        a.add(new Item("סידור", "com.rustybrick.siddur", "תורה ויהדות", "תפילה", "📖"));
        a.add(new Item("זמני היום", "com.gindin.zmanim.android", "תורה ויהדות", "זמנים", "🕐"));
        a.add(new Item("לוח עברי", "com.iend.hebrewcalendar", "תורה ויהדות", "לוח שנה עברי", "📅"));
        a.add(new Item("חב״ד", "org.chabad.mobile.he", "תורה ויהדות", "תוכן חב״ד", "📖"));
        a.add(new Item("Docs", "com.google.android.apps.docs.editors.docs", "כלים", "מסמכים", "📄"));
        a.add(new Item("Sheets", "com.google.android.apps.docs.editors.sheets", "כלים", "גיליונות", "📊"));
        a.add(new Item("Keep", "com.google.android.keep", "כלים", "פתקים", "📝"));
        a.add(new Item("Adobe PDF", "com.adobe.reader", "כלים", "PDF", "📕"));
        a.add(new Item("Word", "com.microsoft.office.word", "כלים", "מסמכים", "📄"));
        a.add(new Item("Excel", "com.microsoft.office.excel", "כלים", "גיליונות", "📊"));
        a.add(new Item("מזג אוויר", "com.accuweather.android", "כלים", "תחזית", "🌤️"));
        a.add(new Item("סורק", "com.gamma.scan", "כלים", "סריקת מסמכים", "📷"));
        a.add(new Item("שופרסל", "com.Shufersal", "קניות", "סופרמרקט", "🛒"));
        a.add(new Item("רמי לוי", "com.superup.ramilevy", "קניות", "סופרמרקט", "🛒"));
        a.add(new Item("וולט", "com.wolt.android", "קניות", "משלוחי מזון", "🍔"));
        a.add(new Item("תן ביס", "com.tenbis.tbapp", "קניות", "משלוחי מזון", "🍔"));
        a.add(new Item("מרכנתיל", "com.mercantile.bank", "בנקים", "חשבון", "🏦"));
        a.add(new Item("בנק יהב", "com.bankyahav.app", "בנקים", "חשבון", "🏦"));
        a.add(new Item("פאגי", "com.pagi.bank", "בנקים", "חשבון", "🏦"));
        a.add(new Item("כאל", "com.cal.il", "בנקים", "כרטיס אשראי", "💳"));
        a.add(new Item("קול הלשון", "com.kolhalashon", "תורה ויהדות", "שיעורי תורה", "🎧"));
        a.add(new Item("בינינו", "com.beinenu", "תורה ויהדות", "תוכן תורני", "📖"));
        a.add(new Item("תפילון", "com.tfilon", "תורה ויהדות", "סידור תפילה", "📖"));
        a.add(new Item("Authenticator", "com.google.android.apps.authenticator2", "כלים", "אימות דו־שלבי", "🔐"));
        a.add(new Item("אנשי קשר", "com.google.android.contacts", "כלים", "אנשי קשר", "👥"));
        a.add(new Item("קבצים", "com.google.android.apps.nbu.files", "כלים", "קבצים", "🗂️"));
        a.add(new Item("מקליט קול", "com.google.android.apps.recorder", "כלים", "הקלטה", "🎙️"));
        a.add(new Item("Samsung Health", "com.sec.android.app.shealth", "בריאות", "בריאות וכושר", "❤️"));
        a.add(new Item("Google Fit", "com.google.android.apps.fitness", "בריאות", "פעילות גופנית", "🏃"));
        a.add(new Item("myVisit", "com.qnomy.myvisit.app", "בריאות", "זימון תורים לשירותים", "📅"));
        a.add(new Item("הראל ביטוח נסיעות", "com.harel360rn", "ביטוח ופנסיה", "ביטוח נסיעות לחו״ל", "🛡️"));
        a.add(new Item("מנורה ON", "com.menora_myway", "ביטוח ופנסיה", "ביטוח רכב ונסיעות", "🛡️"));
        a.add(new Item("Pepper", "com.pepper.ldb", "בנקים", "חשבון בנק במובייל", "🏦"));
        a.add(new Item("בנק מסד", "com.masad.nativeapp", "בנקים", "ניהול חשבון", "🏦"));
        a.add(new Item("דואר פיננסים", "rates.bankhadoar.co.il", "בנקים", "חשבון בנק הדואר", "🏦"));
        a.add(new Item("PayPal", "com.paypal.android.p2pmobile", "בנקים", "תשלומים", "💸"));
        a.add(new Item("איפה בוס", "com.efobus.efobus30", "ניווט ותחבורה", "תחבורה ציבורית בזמן אמת", "🚌"));
        a.add(new Item("אוטובוס קרוב", "com.mosko.bus", "ניווט ותחבורה", "זמני אוטובוסים ורכבות", "🚌"));
        a.add(new Item("My HOT", "il.net.hot.serviceapp", "בית ותקשורת", "שירותי HOT", "📺"));
        a.add(new Item("MyPartner", "il.co.orange.app.myorange", "בית ותקשורת", "שירותי פרטנר", "📱"));
        a.add(new Item("ויקטורי Online", "com.release.victory", "קניות", "סופרמרקט", "🛒"));
        a.add(new Item("אושר סמארט", "com.supersmart.android", "קניות", "סריקה ותשלום באושר עד", "🛒"));
        a.add(new Item("KSP", "com.kspApp.app", "קניות", "קניות חשמל ומחשבים", "🛒"));
        a.add(new Item("זאפ", "com.cellerium.client.zap", "קניות", "השוואת מחירים", "🛒"));
        a.add(new Item("פרייסז", "il.co.PriceZ.android", "קניות", "השוואת מחירי מזון ופארם", "🛒"));
        a.add(new Item("CHP", "com.chp.mobile", "קניות", "השוואת מחירים בסופר", "🛒"));
        a.add(new Item("WhatsApp Business", "com.whatsapp.w4b", "תקשורת", "וואטסאפ לעסקים", "💬"));
        a.add(new Item("Tiny Scanner", "com.appxy.tinyscanner", "כלים", "סריקת מסמכים", "📷"));
        a.add(new Item("Microsoft Authenticator", "com.azure.authenticator", "כלים", "אימות דו־שלבי", "🔐"));
        a.add(new Item("Samsung Notes", "com.samsung.android.app.notes", "כלים", "פתקים", "📝"));
        a.add(new Item("OneNote", "com.microsoft.office.onenote", "כלים", "מחברות ופתקים", "📝"));
        a.add(new Item("מציאת המכשיר שלי", "com.google.android.apps.adm", "כלים", "איתור טלפון אבוד", "📍"));
        a.add(new Item("Bitwarden", "com.x8bit.bitwarden", "כלים", "ניהול סיסמאות", "🔐"));
        a.add(new Item("VLC", "org.videolan.vlc", "כלים", "נגן מדיה", "🎬"));
        a.add(new Item("SmartThings", "com.samsung.android.oneconnect", "כלים", "בית חכם", "🏠"));
        a.add(new Item("Google Home", "com.google.android.apps.chromecast.app", "כלים", "בית חכם", "🏠"));
        a.add(new Item("Google Lens", "com.google.ar.lens", "כלים", "חיפוש חזותי ותרגום", "🔍"));
        a.add(new Item("HebCal", "com.zozo.hebcal", "תורה ויהדות", "תאריכים עבריים ביומן", "📅"));
        a.add(new Item("LinkedIn", "com.linkedin.android", "עבודה ועסקים", "רשת מקצועית וחיפוש עבודה", "💼"));
        a.add(new Item("AllJobs", "com.alljobs.jobssearch", "עבודה ועסקים", "חיפוש עבודה ודרושים", "💼"));
        a.add(new Item("מורנינג חשבונית ירוקה", "com.morning.mobileapp", "עבודה ועסקים", "חשבוניות וניהול עסק", "🧾"));
        a.add(new Item("Trello", "com.trello", "עבודה ועסקים", "ניהול משימות", "📌"));
        a.add(new Item("Notion", "notion.id", "עבודה ועסקים", "מסמכים וניהול ידע", "📓"));
        a.add(new Item("Canva", "com.canva.editor", "עבודה ועסקים", "עיצוב גרפי", "🎨"));
        a.add(new Item("Monday", "com.monday.monday", "עבודה ועסקים", "ניהול עבודה ומשימות", "📌"));
        a.add(new Item("Wix", "com.wix.android", "עבודה ועסקים", "בניית וניהול אתרים", "🌐"));
        a.add(new Item("Google Classroom", "com.google.android.apps.classroom", "לימודים", "כיתה מקוונת", "🎓"));
        a.add(new Item("Moodle", "com.moodle.moodlemobile", "לימודים", "למידה מקוונת", "🎓"));
        a.add(new Item("Duolingo", "com.duolingo", "לימודים", "לימוד שפות", "🦉"));
        a.add(new Item("Quizlet", "com.quizlet.quizletandroid", "לימודים", "כרטיסיות לימוד", "🎓"));
        a.add(new Item("Photomath", "com.microblink.photomath", "לימודים", "פתרון תרגילי מתמטיקה", "➗"));
        a.add(new Item("Khan Academy", "org.khanacademy.android", "לימודים", "שיעורים חינמיים", "🎓"));
        a.add(new Item("Coursera", "org.coursera.android", "לימודים", "קורסים מקוונים", "🎓"));
        a.add(new Item("Udemy", "com.udemy.android", "לימודים", "קורסים מקוונים", "🎓"));
        a.add(new Item("משוב", "com.mashov.main", "לימודים", "ציונים, שעות ודואר לתלמידים והורים", "🏫"));
        a.add(new Item("יד2", "com.goldtouch.ct.yad2", "נדל״ן ודיור", "דירות, רכב ויד שנייה", "🏠"));
        a.add(new Item("easy איזי", "easy.co.il.easy3", "בעלי מקצוע", "חיפוש עסקים ובעלי מקצוע", "🔧"));
        a.add(new Item("Booking.com", "com.booking", "תיירות", "הזמנת מלונות", "🏨"));
        a.add(new Item("Airbnb", "com.airbnb.android", "תיירות", "הזמנת אירוח", "🏠"));
        a.add(new Item("Tripadvisor", "com.tripadvisor.tripadvisor", "תיירות", "מלונות ואטרקציות", "✈️"));
        a.add(new Item("Skyscanner", "net.skyscanner.android.main", "תיירות", "חיפוש טיסות", "✈️"));
        a.add(new Item("כללית active+", "co.il.move_club.app1", "בריאות", "אפליקציית כללית מושלם ופעילות", "🏃"));
        a.add(new Item("מכבי upapp", "co.il.move_club.maccabiMove", "בריאות", "אפליקציית מכבי לפעילות ובריאות", "🏃"));
        a.add(new Item("yes+", "il.co.yes.yesgo", "בית ותקשורת", "שירותי yes (תוכן טלוויזיה — לא פתוח לכתחילה)", "📺"));
        a.add(new Item("929 תנ״ך ביחד", "il.ac.cet.ntn", "תורה ויהדות", "פרק תנ״ך יומי", "📖"));
        a.add(new Item("TorahAnytime", "com.torahanytime.betaapp", "תורה ויהדות", "שיעורי תורה באנגלית", "🎧"));
        a.add(new Item("ClassDojo", "com.classdojo.android", "לימודים", "קשר מורה־הורים־תלמיד", "🏫"));
        a.add(new Item("Google Family Link", "com.google.android.apps.kids.familylink", "כלים", "פיקוח הורים על מכשירי ילדים", "👨‍👩‍👧"));
        a.add(new Item("Baby Connect", "com.seacloud.bc", "בריאות", "מעקב תינוק: האכלה, שינה וגדילה", "👶"));
        a.add(new Item("Life360", "com.life360.android.safetymapd", "כלים", "שיתוף מיקום משפחתי", "📍"));
        a.add(new Item("HappyCow", "com.hcceg.veg.compassionfree", "תיירות", "מסעדות טבעוניות וצמחוניות", "🥗"));
        // END GENERATED CATALOG ITEMS
        return a;
    }

    public static List<Item> all(android.content.Context c) {
        List<Item> a = all();
        try {
            org.json.JSONArray extra = Store.config(c).optJSONArray("catalog_extra");
            if (extra != null) {
                for (int i = 0; i < extra.length(); i++) {
                    org.json.JSONObject o = extra.optJSONObject(i);
                    if (o == null) continue;
                    String pkg = o.optString("pkg");
                    if (pkg.length() == 0 || find(pkg) != null) continue;
                    String cat = o.optString("category", "");
                    if (cat.length() == 0) cat = "אושר לכולם";
                    String desc = o.optString("desc", "");
                    if (desc.length() == 0)
                        desc = "אושר לכולם • להתקנה מ־Google Play";
                    String icon = o.optString("icon", "");
                    if (icon.length() == 0) icon = "📱";
                    a.add(new Item(o.optString("name", pkg), pkg, cat, desc, icon));
                }
            }
        } catch (Exception ignored) { android.util.Log.w("Shmira", "ignored", ignored); }
        return a;
    }

    public static Item find(String pkg) {
        for (Item i : all()) if (i.pkg.equals(pkg)) return i;
        return null;
    }

    public static boolean contains(String pkg) { return find(pkg) != null; }

    public static String iconResName(String pkg) {
        return "store_" + pkg.toLowerCase().replaceAll("[^a-z0-9]", "_");
    }

    /** Names as they may appear on the Google Play details page (Hebrew or English). */
    public static String[] aliases(String pkg) {
        Item i = find(pkg);
        String extra = "";
        // BEGIN GENERATED ALIASES (data/registry.json)
        if ("com.whatsapp".equals(pkg)) extra = "WhatsApp|וואטסאפ";
        else if ("com.google.android.gm".equals(pkg)) extra = "Gmail";
        else if ("us.zoom.videomeetings".equals(pkg)) extra = "Zoom";
        else if ("com.google.android.apps.tachyon".equals(pkg)) extra = "Meet";
        else if ("com.waze".equals(pkg)) extra = "Waze";
        else if ("com.google.android.apps.maps".equals(pkg)) extra = "Maps|מפות";
        else if ("com.tranzmate".equals(pkg)) extra = "Moovit|מוביט";
        else if ("com.unicell.pangoandroid".equals(pkg)) extra = "Pango|פנגו";
        else if ("air.com.cellogroup.Cellopark".equals(pkg)) extra = "Cello|סלו";
        else if ("co.hopon.client".equals(pkg)) extra = "HopOn|רב-פס|רב־פס";
        else if ("com.pcentra.ravkavonlinemobile".equals(pkg)) extra = "Rav-Kav|רב-קו|רב־קו";
        else if ("com.gettaxi.android".equals(pkg)) extra = "Gett|גט";
        else if ("com.leumi.leumiwallet".equals(pkg)) extra = "Leumi|לאומי";
        else if ("com.ideomobile.hapoalim".equals(pkg)) extra = "Hapoalim|הפועלים";
        else if ("com.ideomobile.discount".equals(pkg)) extra = "Discount|דיסקונט";
        else if ("com.MizrahiTefahot.nh".equals(pkg)) extra = "Mizrahi|מזרחי";
        else if ("clalit.android".equals(pkg)) extra = "Clalit|כללית";
        else if ("com.ideomobile.maccabi".equals(pkg)) extra = "Maccabi|מכבי";
        else if ("org.meuhedet.android".equals(pkg)) extra = "Meuhedet|מאוחדת";
        else if ("leumit.mobile".equals(pkg)) extra = "Leumit|לאומית";
        else if ("com.govil.mygov".equals(pkg)) extra = "MyGov";
        else if ("com.alert.meserhadash".equals(pkg)) extra = "פיקוד העורף|Home Front";
        else if ("org.sefaria.sefaria".equals(pkg)) extra = "Sefaria|ספריא";
        else if ("com.google.android.apps.translate".equals(pkg)) extra = "Translate|תרגום";
        else if ("com.google.android.apps.docs".equals(pkg)) extra = "Drive";
        else if ("com.google.android.calendar".equals(pkg)) extra = "Calendar|יומן";
        else if ("com.google.android.deskclock".equals(pkg)) extra = "Clock|שעון";
        else if ("com.google.android.calculator".equals(pkg)) extra = "Calculator|מחשבון";
        else if ("com.google.android.apps.photos".equals(pkg)) extra = "Photos|תמונות";
        // END GENERATED ALIASES
        String all = (i != null ? i.name : "") + "|" + extra;
        return all.split("\\|");
    }
}
