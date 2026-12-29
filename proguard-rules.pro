# Shmira obfuscation — keep only names Android/Google resolve by reflection/manifest
-keep class com.shmira.app.MainActivity
-keep class com.shmira.app.GuardService
-keep class com.shmira.app.GuardAccessibilityService
-keep class com.shmira.app.BlockActivity
-keep class com.shmira.app.BootReceiver
-keep class com.shmira.app.PackageReceiver
-keep class com.shmira.app.AdminReceiver
-keep class com.shmira.app.UpdateProvider
-keepclassmembers class * extends android.app.Activity {
    protected void onCreate(android.os.Bundle);
    protected void onResume();
    protected void onPause();
    protected void onDestroy();
    protected void onActivityResult(int,int,android.content.Intent);
    public void onBackPressed();
}
-keepclassmembers class * extends android.app.Service {
    public void onCreate();
    public int onStartCommand(android.content.Intent,int,int);
    public android.os.IBinder onBind(android.content.Intent);
    public void onDestroy();
}
-keepclassmembers class * extends android.content.BroadcastReceiver {
    public void onReceive(android.content.Context,android.content.Intent);
}
-keepclassmembers class * extends android.content.ContentProvider {
    public boolean onCreate();
    public android.database.Cursor query(android.net.Uri,java.lang.String[],java.lang.String,java.lang.String[],java.lang.String);
    public java.lang.String getType(android.net.Uri);
    public android.net.Uri insert(android.net.Uri,android.content.ContentValues);
    public int delete(android.net.Uri,java.lang.String,java.lang.String[]);
    public int update(android.net.Uri,android.content.ContentValues,java.lang.String,java.lang.String[]);
    public android.os.ParcelFileDescriptor openFile(android.net.Uri,java.lang.String);
}
-keepclassmembers class * extends android.accessibilityservice.AccessibilityService {
    public void onAccessibilityEvent(android.view.accessibility.AccessibilityEvent);
    public void onInterrupt();
    protected void onServiceConnected();
}
-keep class com.google.android.gms.** { *; }
-keep class com.google.firebase.** { *; }
-keep class androidx.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
-dontwarn **
-keepattributes Signature,InnerClasses,EnclosingMethod
