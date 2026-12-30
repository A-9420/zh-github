package com.macang.keyvault;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

/**
 * v3.8.0：把「签名完成的 APK」从 cache/out 暴露成 content:// 给系统安装器读。
 * targetSdk 34 下 file:// 交给安装器会 FileUriExposedException，零第三方依赖，
 * 因此自实现一个只读、不导出、只授权单次 Intent 的 Provider。
 */
public class OutProvider extends ContentProvider {

    public static final String AUTHORITY = "com.macang.keyvault.out";
    public static File outDir;

    public static File dir(android.content.Context c) {
        if (outDir == null) outDir = new File(c.getCacheDir(), "out");
        if (!outDir.exists()) outDir.mkdirs();
        return outDir;
    }

    public static Uri uriFor(String fileName) {
        return Uri.parse("content://" + AUTHORITY + "/out/" + Uri.encode(fileName));
    }

    @Override
    public boolean onCreate() {
        if (outDir == null && getContext() != null) outDir = new File(getContext().getCacheDir(), "out");
        return true;
    }

    private File resolve(Uri uri) {
        List<String> seg = uri.getPathSegments();
        if (seg == null || seg.size() < 2 || outDir == null) return null;
        String name = seg.get(seg.size() - 1);
        if (name.contains("..")) return null;
        return new File(outDir, name);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolve(uri);
        if (f == null || !f.exists()) throw new FileNotFoundException("签名包不存在");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = resolve(uri);
        if (f == null || !f.exists()) return null;
        String[] cols = projection != null && projection.length > 0
                ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
            else row[i] = null;
        }
        c.addRow(row);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
