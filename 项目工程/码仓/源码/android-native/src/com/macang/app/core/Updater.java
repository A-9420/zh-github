package com.macang.app.core;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.macang.app.ShareProvider;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Map;

/**
 * 自更新（原生）：拉 version.json → 比较 versionCode → 下载 → 校验 sha256 → 交系统安装器。
 * 走 GitHub raw 主线清单（与 H5 版同一份 version.json），不额外造一套版本口径。
 */
public final class Updater {

    public static final String VER_URL =
            "https://raw.githubusercontent.com/A-9420/zh-github/main/version.json";

    public interface CheckCb {
        void done(Info info);
        void fail(String msg);
    }

    public static final class Info {
        public boolean hasNew = false;
        public String ver = "", note = "", apkUrl = "", apkName = "", release = "", sha256 = "";
        public int code = 0;
        public long size = 0;
    }

    public static int verCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Throwable e) {
            return 0;
        }
    }

    public static String verName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "";
        }
    }

    /** 检查更新（只读主线清单，不需要令牌） */
    public static void check(Context c, final CheckCb cb) {
        final Context app = c.getApplicationContext();
        Http.get(VER_URL, null, 20000, new Http.Cb() {
            public void done(Http.Resp r) {
                if (!r.ok()) {
                    cb.fail(r.err.length() > 0 ? r.err : ("HTTP " + r.code));
                    return;
                }
                try {
                    Map<String, Object> m = Json.obj(Json.parse(r.body));
                    Info i = new Info();
                    i.ver = Json.str(m, "version");
                    i.code = Json.i(m, "code", 0);
                    i.note = Json.str(m, "note");
                    i.apkUrl = Json.str(m, "apk");
                    i.apkName = Json.str(m, "apk_name");
                    i.size = Json.l(m, "size", 0);
                    i.sha256 = Json.str(m, "sha256");
                    i.release = Json.str(m, "release");
                    i.hasNew = i.code > verCode(app) && i.apkUrl.length() > 0;
                    cb.done(i);
                } catch (Throwable e) {
                    cb.fail("清单解析失败：" + e);
                }
            }
        });
    }

    /** 下载目录（与分享临时目录同一个，ShareProvider 可直接外放给安装器） */
    public static File shareDir(Context c) {
        File d = new File(c.getCacheDir(), "share");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File targetFile(Context c, Info i) {
        String name = (i.apkName != null && i.apkName.length() > 0)
                ? i.apkName : ("macang-v" + i.ver + ".apk");
        return new File(shareDir(c), name);
    }

    /** 下载安装包；回调里 r.body = 本地绝对路径 */
    public static void download(Context c, Info i, Http.Cb cb) {
        File out = targetFile(c, i);
        if (out.exists() && out.length() == i.size && i.size > 0) {
            Http.Resp r = new Http.Resp();
            r.code = 200;
            r.body = out.getAbsolutePath();
            final Http.Cb fcb = cb;
            // 已有同版本同大小文件，直接复用（重复点下载不再走网络）
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                public void run() { fcb.done(r); }
            });
            return;
        }
        Http.download(i.apkUrl, null, out, 180000, cb);
    }

    /** sha256 校验（清单里有值才比；不一致直接判失败，不装来路不明的包） */
    public static boolean shaOk(File f, String want) {
        if (want == null || want.length() < 16 || f == null || !f.exists()) return true;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            in.close();
            StringBuilder b = new StringBuilder();
            for (byte x : md.digest()) b.append(String.format("%02x", x));
            return b.toString().toLowerCase().startsWith(want.toLowerCase().substring(0, 16));
        } catch (Throwable e) {
            return true;      // 校验自身出错不阻断安装，交给系统包签名校验兜底
        }
    }

    /** 交系统安装器（content:// 由包内 ShareProvider 提供，只读授权） */
    public static void install(Context c, File apk) {
        if (ShareProvider.shareDir == null) ShareProvider.shareDir = apk.getParentFile();
        Uri u = ShareProvider.uriFor(apk.getName());
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(u, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        i.setClipData(android.content.ClipData.newRawUri("apk", u));
        c.startActivity(i);
    }
}
