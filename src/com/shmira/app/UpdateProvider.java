package com.shmira.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** Minimal file provider for in-app update APK installation. */
public class UpdateProvider extends ContentProvider {
    public static Uri uriFor(android.content.Context c, File f) {
        return Uri.parse("content://com.shmira.app.fileprovider/" + f.getName());
    }

    public boolean onCreate() { return true; }

    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File dir = new File(getContext().getCacheDir(), "updates");
        File f = new File(dir, uri.getLastPathSegment());
        try {
            if (!f.getCanonicalPath().startsWith(dir.getCanonicalPath()))
                throw new FileNotFoundException(uri.toString());
        } catch (java.io.IOException e) { throw new FileNotFoundException(uri.toString()); }
        if (!f.exists()) throw new FileNotFoundException(uri.toString());
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    public Uri insert(Uri uri, ContentValues values) { return null; }
    public int delete(Uri uri, String s, String[] a) { return 0; }
    public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
