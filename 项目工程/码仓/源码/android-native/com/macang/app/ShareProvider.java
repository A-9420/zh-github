package com.macang.app;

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
 * 把缓存目录里的临时文件暴露成 content:// 供系统分享面板（微信 / QQ / 邮件等）读取。
 * 只读、不导出、仅在带授权标记的 Intent 里可访问。
 */
public class ShareProvider extends ContentProvider {

    public static final String AUTHORITY = "com.macang.app.files";
    /** 分享临时文件所在目录，由 MainActivity 在启动 / 分享前设置 */
    public static File shareDir;

    public static Uri uriFor(String fileName) {
        return Uri.parse("content://" + AUTHORITY + "/share/" + Uri.encode(fileName));
    }

    @Override
    public boolean onCreate() {
        if (shareDir == null && getContext() != null) {
            shareDir = new File(getContext().getCacheDir(), "share");
        }
        return true;
    }

    private File resolve(Uri uri) {
        List<String> seg = uri.getPathSegments();
        if (seg == null || seg.size() < 2 || shareDir == null) return null;
        String name = seg.get(seg.size() - 1);
        if (name.contains("..")) return null;
        return new File(shareDir, name);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolve(uri);
        if (f == null || !f.exists()) throw new FileNotFoundException("分享文件不存在");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = resolve(uri);
        if (f == null || !f.exists()) return null;
        String[] cols = projection != null && projection.length > 0
                ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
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
        String n = uri.getLastPathSegment();
        return MainActivity.AssetServer.mimeOf(n == null ? "" : n);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
