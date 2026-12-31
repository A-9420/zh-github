package com.macang.keyvault;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.os.Build;
import android.os.PersistableBundle;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    // ---------- 配色 ----------
    static final int C_BG      = 0xFF0D1117;
    static final int C_CARD    = 0xFF161B22;
    static final int C_CARD2   = 0xFF1C2128;
    static final int C_BORDER  = 0xFF30363D;
    static final int C_TEXT    = 0xFFE6EDF3;
    static final int C_MUTED   = 0xFF8B949E;
    static final int C_GREEN   = 0xFF238636;
    static final int C_GREEN_LT= 0xFF3FB950;
    static final int C_RED     = 0xFFDA3633;
    static final int C_AMBER   = 0xFFD29922;

    static final int PAGE_KEY    = 0;
    static final int PAGE_GEN    = 1;
    static final int PAGE_VAULT  = 2;
    static final int PAGE_VERIFY = 3;
    static final int PAGE_SIGN   = 4;
    static final int PAGE_BACKUP = 5;
    static final int PAGE_ABOUT  = 6;
    static final int PAGE_DETAIL = 7;
    static final int PAGE_ENTRY  = 8;
    static final int PAGE_HISTORY = 9;   // v3.8.13：签名记录
    static final int PAGE_LOG     = 10;  // v3.8.20：密钥使用日志（全量）
    static final int PAGE_AUDIT   = 11;  // v3.8.27：目录体检（抽屉直达）
    static final int PAGE_INSTLOG = 12;  // v3.8.31：安装回执汇总

    static final String[] TITLES = {"我的密钥", "生成新密钥", "口令保险箱", "校验 APK 签名",
            "签名 APK", "导出与备份", "关于", "密钥详情", "条目详情", "签名记录", "密钥使用日志", "目录体检",
            "安装回执"};

    static final int REQ_IMPORT = 1001;
    static final int REQ_EXPORT = 1002;
    static final int REQ_APK    = 1003;
    static final int REQ_NOTE   = 1004;
    static final int REQ_SIGN_SRC  = 1005;
    static final int REQ_SIGN_SAVE = 1006;
    static final int REQ_REG_APK    = 1007;   // v3.0.0：登记已发布包时选 APK 自动读名/大小/指纹
    static final int REQ_BUNDLE     = 1008;   // v3.2.0：导出整包备份 zip
    static final int REQ_SAVE_TREE  = 1009;   // v3.8.4：一次性授权「下载/码仓/私钥」固定保存目录
    static final int REQ_SIGN_SRC_MULTI = 1010; // v3.8.13：批量签名（多选 APK）
    static String regKeySha;                  // 本次登记归属哪把钥匙

    Vault vault;
    FrameLayout root;
    LinearLayout contentWrap;
    TextView titleView;
    ScrollView host;
    LinearLayout drawer;
    View scrim;
    TextView menuBtn;
    View edgeRef;
    View toastRef;

    int current = PAGE_KEY;
    boolean drawerOpen = false;

    final Handler ui = new Handler(Looper.getMainLooper());

    // 生成页状态
    EditText fAlias, fYears, fPw, fCN, fOU, fO, fL, fST, fC;
    int selBits = 4096;
    String selAlg = X509Gen.ALG_SHA384_RSA;
    TextView bitsChip, sha256Chip, sha384Chip;

    // 校验页状态
    String verifyResult = null;
    String verifyScheme = null;

    // 导入暂存
    byte[] pendingImport;

    // 签名页状态
    String signSrcName;
    byte[] signSrcBytes;
    byte[] signOutBytes;
    String signOutFp;
    String signOutInfo;
    String signKeySource = null;   // null = 本机当前密钥；非空 = 保险箱条目名
    // v3.8.7：签完自动落盘的路径文案 + 装完即走（卸完自动续装）的待装包名
    String signSavedTo = null;
    // v3.8.10：预检文案落成字段，避免「装好后界面仍写着没装」这种二次查询打架
    String signPrecheck = null;
    // v3.8.27：安装回执日志（ts|pkg|outName|ok|cause），记录页据此显示「上次装这包的结果」
    // v3.8.28：批量装包队列（勾选的产物名，一次只拉一个安装器，回来接着下一个）
    java.util.List<String> installQueue = new java.util.ArrayList<String>();
    String installQueueNote = null;
    int installQueueTotal = 0;      // v3.8.29：本批一共几个
    int installQueueDone = 0;       // v3.8.29：已经拉起过几个
    String installQueueCurrent = null; // v3.8.29：正在装的那个
    boolean logFailOnly = false;    // v3.8.29：日志页「只看失败」
    boolean logFailOnlyLoaded = false;
    // v3.8.30：本批每一次装包的结果（{产物名, 结果}），跑完后出汇总 + 可导出 CSV
    java.util.List<String[]> installQueueResults = new java.util.ArrayList<String[]>();
    String histInst = null;          // v3.8.30：记录页按安装状态筛 ""|ok|fail|none
    boolean histInstLoaded = false;
    int bakShown = 10;              // v3.8.31：备份卡一次显示几条（可分页）
    String logCause = "";           // v3.8.31：只为失败原因筛 ""|1|2|3|5
    int instSort = 0;               // v3.8.32：回执页排序 0=新→旧 1=失败率高→低 2=失败最多前 5
    int histSort = 0;               // v3.8.32：记录页排序 0=时间 1=体积 2=安装状态 3=包名
    int bakSort = 0;                // v3.8.33：备份排序 0=体积 1=时间
    boolean histSortAsc = false;    // v3.8.34：记录页排序方向（默认降序=新的大的在前）
    java.util.Set<String> bakSel = new java.util.HashSet<String>();  // v3.8.33：上次勾选的备份（会话内记住）
    // v3.8.11：当前打开的模态弹窗（状态一变就收掉，避免旧弹窗挡在屏幕上）
    android.app.Dialog modal = null;
    // v3.8.11：签名那一刻「本机已装」的证书指纹，用于回来时判断预检是否失效
    String precheckInstFp = null;

    // ===== v3.8.13 =====
    /** 选包即体检的结果（还没签就先告诉你装不装得上） */
    String srcPrecheck = null;
    /** 刚装好的目标包，用于结果卡「打开这个 App」 */
    String installedPkg = null;
    /** v3.8.19：签名记录页的包名筛选词（空=全部） */
    String histFilter = null;        // v3.8.20：持久化到 prefs，重进页面不丢（null=未从 prefs 取过）
    String histKeyFp = null;         // v3.8.25：记录页按签名密钥快捷筛（存 keySha 前缀，null=不筛）
    String logFilter = "";           // v3.8.20：日志页筛选
    boolean logSummary = false;      // v3.8.21：日志页「按密钥汇总」视图（旧开关，保留兼容）
    int logView = 0;                 // v3.8.24：日志页视图 0=明细 1=按密钥汇总 2=按包名汇总
    int histRange = 0;               // v3.8.21：记录页时间维度 0=全部 1=24h 2=7天
    String signOutExistHint = null;  // v3.8.21：同名产物已存在提示
    final java.util.Set<String> batchPickMemo = new java.util.HashSet<String>();  // v3.8.21：本进程内记住批量勾选
    // v3.8.22：记录页刚删掉的一条（可在本页撤销）
    String undoRow = null;
    // v3.8.22：私钥目录体检结果缓存（null=未扫）
    java.util.List<String[]> outAudit = null;
    // v3.8.22：签名页「最近签过的源包」（最多 3 个，来自 prefs recentSrc）
    java.util.List<String> recentSrc = new java.util.ArrayList<String>();
    // v3.8.22：保险箱列表搜索词
    String vaultQ = "";
    // v3.8.23：保险箱类型快捷筛 0=全部 1=只看密钥 2=只看非密钥
    int vaultKindFilter = 0;
    // v3.8.23：清空全部记录后可在本页恢复
    String undoWipe = null;
    /** 保存目录授权已失效（系统回收），下次落盘前需重新授权 */
    boolean saveTreeBroken = false;
    String pendingPkg = null;
    boolean pendingAutoInstall = false;
    boolean pendingNotified = false;
    // v3.8.9：授权后自动续装 + 安装结果自动收尾
    boolean pendingGrant = false;
    boolean pendingInstalling = false;
    long pendingSince = 0L;
    String pendingFp = null;   // 待装包重签后的证书前 8 位，用来确认「装上的确实是这一份」
    String detailTarget = null;
    int detailFrom = PAGE_KEY;
    String exportTarget = null;
    // 详情子页看的是哪一把：null=当前密钥，非空=保险箱条目名
    final HashMap<String, X509Gen.Result> detailCache = new HashMap<String, X509Gen.Result>();
    // v3.5.0：「已发布的包」默认只列最近 6 条，展开态只写内存（不持久化——用户明确不要记忆展开）
    boolean relExpanded = false;
    // v3.6.0：给「缺指纹」的老记录补指纹时，强制写到这个包名下（同名覆盖，不新增一条）
    String fixReleaseName = null;
    String entryTarget = null;     // 保险箱条目详情看的是哪一条
    EditText fSignPw;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        vault = new Vault(this);
        vault.seedOnce();
        vault.normalizeKeystoreNames();
        restorePending();
        try {
            getWindow().setStatusBarColor(C_BG);
            getWindow().setNavigationBarColor(C_BG);
        } catch (Throwable ignored) {
        }
        buildShell();
        render(PAGE_KEY);
    }

    // ============================================================
    // 骨架 + 抽屉
    // ============================================================

    void buildShell() {
        root = new FrameLayout(this);
        root.setBackgroundColor(C_BG);

        contentWrap = new LinearLayout(this);
        contentWrap.setOrientation(LinearLayout.VERTICAL);

        // 顶栏
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), 0, dp(12), 0);
        bar.setBackgroundColor(C_BG);

        menuBtn = tv("☰", 22, C_TEXT);
        menuBtn.setGravity(Gravity.CENTER);
        menuBtn.setPadding(dp(14), dp(14), dp(14), dp(14));
        menuBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openDrawer(); }
        });
        bar.addView(menuBtn, new LinearLayout.LayoutParams(WRAP, WRAP));

        titleView = tv("我的密钥", 17, C_TEXT);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setPadding(dp(6), 0, 0, 0);
        bar.addView(titleView, new LinearLayout.LayoutParams(0, WRAP, 1f));

        TextView badge = tv("离线", 11, C_GREEN_LT);
        badge.setPadding(dp(9), dp(3), dp(9), dp(3));
        badge.setBackground(bg(0x1F3FB950, dp(10), C_GREEN_LT, 1));
        bar.addView(badge);

        contentWrap.addView(bar, new LinearLayout.LayoutParams(MATCH, dp(56)));

        host = new ScrollView(this);
        host.setFillViewport(true);
        host.setBackgroundColor(C_BG);
        host.setVerticalScrollBarEnabled(false);
        host.setHorizontalScrollBarEnabled(false);
        host.setOverScrollMode(View.OVER_SCROLL_NEVER);
        host.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        contentWrap.addView(host, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        root.addView(contentWrap, new FrameLayout.LayoutParams(MATCH, MATCH));

        // 遮罩
        scrim = new View(this);
        scrim.setBackgroundColor(0xBB000000);
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeDrawer(); }
        });
        root.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        // 抽屉
        drawer = buildDrawer();
        int dw = (int) (getResources().getDisplayMetrics().widthPixels * 0.79f);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dw, MATCH);
        drawer.setLayoutParams(dlp);
        drawer.setVisibility(View.GONE);
        drawer.setTranslationX(-dw);
        root.addView(drawer);

        // 左边缘手势
        View edge = new View(this);
        edgeRef = edge;
        FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(dp(22), MATCH);
        edge.setBackgroundColor(0x00000000);
        edge.setLayoutParams(ep);
        edge.setOnTouchListener(new View.OnTouchListener() {
            float downX = 0;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) { downX = e.getX(); return true; }
                if (e.getAction() == MotionEvent.ACTION_MOVE && e.getX() - downX > dp(16)) {
                    openDrawer();
                    return true;
                }
                return false;
            }
        });
        root.addView(edge);

        setContentView(root);
    }

    LinearLayout buildDrawer() {
        LinearLayout d = new LinearLayout(this);
        d.setOrientation(LinearLayout.VERTICAL);
        d.setBackgroundColor(C_CARD);

        // 头部
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(20), dp(30), dp(20), dp(20));
        head.setBackgroundColor(0xFF10151C);

        TextView logo = tv("🗝", 30, C_GREEN_LT);
        head.addView(logo);

        TextView nm = tv("码仓钥匙箱", 18, C_TEXT);
        nm.setTypeface(Typeface.DEFAULT_BOLD);
        nm.setPadding(0, dp(8), 0, 0);
        head.addView(nm);

        TextView sub = tv("本地离线 · 密钥不出机", 12, C_MUTED);
        sub.setPadding(0, dp(3), 0, 0);
        head.addView(sub);

        d.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        // 分隔
        d.addView(hairline());

        addMenuItem(d, "🗝", "我的密钥", PAGE_KEY);
        addMenuItem(d, "⚡", "生成新密钥", PAGE_GEN);
        addMenuItem(d, "🔒", "口令保险箱", PAGE_VAULT);
        addMenuItem(d, "✅", "校验 APK 签名", PAGE_VERIFY);
        addMenuItem(d, "🔏", "签名 APK", PAGE_SIGN);
        addMenuItem(d, "📜", "签名记录", PAGE_HISTORY);
        addMenuItem(d, "📲", "安装回执", PAGE_INSTLOG);
        addMenuItem(d, "🧹", "体检 & 清理", PAGE_AUDIT);
        addMenuItem(d, "📄", "导出与备份", PAGE_BACKUP);
        addMenuItem(d, "ℹ️", "关于", PAGE_ABOUT);

        // 导入入口
        LinearLayout importRow = menuRow("📥", "导入已有 keystore", new View.OnClickListener() {
            @Override public void onClick(View v) { closeDrawer(); startImport(); }
        });
        d.addView(importRow);

        View spacer = new View(this);
        d.addView(spacer, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        d.addView(hairline());
        TextView foot = tv("v" + appVer() + " · 加固版 · 业务代码已加密\n不联网 · 无网络权限 · 壳 + 混淆", 11, C_MUTED);
        foot.setPadding(dp(20), dp(14), dp(20), dp(22));
        foot.setLineSpacing(dp(3), 1f);
        d.addView(foot, new LinearLayout.LayoutParams(MATCH, WRAP));

        return d;
    }

    void addMenuItem(LinearLayout parent, String icon, String label, final int page) {
        LinearLayout row = menuRow(icon, label, new View.OnClickListener() {
            @Override public void onClick(View v) {
                render(page);
            }
        });
        parent.addView(row);
    }

    LinearLayout menuRow(String icon, String label, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(15), dp(20), dp(15));

        TextView ic = tv(icon, 16, C_TEXT);
        ic.setGravity(Gravity.CENTER);
        ic.setWidth(dp(30));
        row.addView(ic);

        TextView tx = tv(label, 15, C_TEXT);
        tx.setPadding(dp(12), 0, 0, 0);
        row.addView(tx, new LinearLayout.LayoutParams(0, WRAP, 1f));

        row.setOnClickListener(l);
        row.setClickable(true);
        return row;
    }

    void openDrawer() {
        if (drawerOpen) return;
        drawerOpen = true;
        if (edgeRef != null) edgeRef.setVisibility(View.GONE);
        drawer.setVisibility(View.VISIBLE);
        scrim.setVisibility(View.VISIBLE);
        scrim.setAlpha(0f);
        drawer.animate().translationX(0f).setDuration(210).start();
        scrim.animate().alpha(1f).setDuration(210).start();
    }

    void closeDrawer() {
        if (!drawerOpen) return;
        drawerOpen = false;
        int dw = drawer.getWidth();
        if (dw == 0) dw = (int) (getResources().getDisplayMetrics().widthPixels * 0.79f);
        drawer.animate().translationX(-dw).setDuration(180).start();
        scrim.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
            @Override public void run() {
                scrim.setVisibility(View.GONE);
                drawer.setVisibility(View.GONE);
                if (edgeRef != null) edgeRef.setVisibility(View.VISIBLE);
            }
        }).start();
    }

    // ============================================================
    // v3.8.10：待装/待授权状态落盘，进程被系统回收后仍能续装
    // ============================================================
    /** v3.8.12：复制文本到剪贴板 */
    void copyText(String v) {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("macang", v));
            toast("已复制：" + v);
        } catch (Throwable t) { toast("复制失败：" + t); }
    }

    void dismissModal() {
        try { if (modal != null && modal.isShowing()) modal.dismiss(); } catch (Throwable ignored) { }
        modal = null;
    }

    /** v3.8.11：直接打开「下载/码仓/私钥」目录，签好的包就在里面 */
    void openSavedDir() {
        if (savedTree() == null) { toast("还没授权保存目录，先点「换一处」或「存到 下载/码仓/私钥」"); return; }
        dismissModal();
        Uri tree = Uri.parse(savedTree());
        Uri dir = null;
        try {
            String did = prefs().getString("saveDirId", null);
            if (did == null) {
                String docId = android.provider.DocumentsContract.getTreeDocumentId(tree);
                Uri root = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId);
                Uri d1 = SUB1.equals(docName(root)) ? root : childDir(root, SUB1);
                Uri d2 = childDir(d1, SUB2);
                did = android.provider.DocumentsContract.getDocumentId(d2);
                prefs().edit().putString("saveDirId", did).apply();
            }
            dir = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, did);
        } catch (Throwable ignored) { }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(dir != null ? dir : tree, "vnd.android.document/directory");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            toast("已打开 下载/码仓/私钥");
        } catch (Throwable t) {
            errDialog("打不开目录", "本机没有能浏览该目录的应用。\n请用系统「文件管理 → 下载 → 码仓 → 私钥」手动打开。\n原始信息：" + t);
        }
    }

    void persistPending() {
        prefs().edit()
                .putString("pPkg", pendingPkg)
                .putString("pFp", pendingFp)
                .putBoolean("pAuto", pendingAutoInstall)
                .putBoolean("pInst", pendingInstalling)
                .putBoolean("pNoti", pendingNotified)
                .putBoolean("pGrant", pendingGrant)
                .putLong("pSince", pendingSince)
                .apply();
    }

    void restorePending() {
        android.content.SharedPreferences p = prefs();
        pendingPkg = p.getString("pPkg", null);
        pendingFp = p.getString("pFp", null);
        pendingAutoInstall = p.getBoolean("pAuto", false);
        pendingInstalling = p.getBoolean("pInst", false);
        pendingNotified = p.getBoolean("pNoti", false);
        pendingGrant = p.getBoolean("pGrant", false);
        pendingSince = p.getLong("pSince", 0L);
        if (pendingPkg == null) {
            pendingAutoInstall = false;
            pendingInstalling = false;
            pendingGrant = false;
        }
    }

    // ============================================================
    // v3.8.7 装完即走：从「应用信息」卸载回来后自动接着装
    // ============================================================
    @Override
    protected void onResume() {
        super.onResume();
        // A. v3.8.9：从「安装未知应用」授权页回来 —— 已允许就自动接着装，不用再手点一次
        if (pendingGrant) {
            boolean can = true;
            try { can = getPackageManager().canRequestPackageInstalls(); } catch (Throwable ignored) { }
            if (can) {
                pendingGrant = false;
                persistPending();
                toast("✅ 已授权「安装未知应用」，正在接着装…");
                ui.postDelayed(new Runnable() {
                    @Override public void run() { if (signOutBytes != null) installNow(); }
                }, 400);
                return;
            }
        }
        // B. v3.8.9：已交给安装器 —— 回来时若目标包真装上了、签名也对得上，就地收尾并刷新预检
        if (pendingInstalling && pendingPkg != null) {
            ApkMeta cur = installedOf(pendingPkg);
            if (cur != null && cur.err == null && pendingFp != null && cur.cert != null
                    && cur.cert.equalsIgnoreCase(pendingFp)) {
                String label = appLabelOf(pendingPkg);
                String ver = cur.ver + "（" + cur.vc + "）";
                pendingInstalling = false;
                pendingAutoInstall = false;
                pendingNotified = false;
                pendingFp = null;
                dismissModal();
                installedPkg = pendingPkg;
                precheckInstFp = cur.cert;
                signPrecheck = "目标包  " + pendingPkg + " · 已装 " + ver
                        + "\n预检  ✅ 本机已装的就是这一份（签名与本包一致），可再次覆盖安装";
                addInstallLog(pendingPkg, outNameFor(pendingPkg + ".apk"), true, "");
                toast("✅ 已装好「" + label + "」" + ver + "，签名与这份一致");
                persistPending();
                render(current);
                // v3.8.30：给这一个盖上「装上」
                if (installQueueTotal > 0) queueMark("装上");
                // v3.8.28：批量装包——装好一个接着装下一个
                if (installQueue != null && !installQueue.isEmpty()) {
                    installQueueNote = "批量装包：已完成 " + (installQueue.size());
                    advanceInstallQueue();
                }
                return;
            }
            // v3.8.26：从安装器回来但没装上——别只清标记，当场把「为什么没装上」说清楚
            final String fpWanted = pendingFp;
            final String pkgWanted = pendingPkg;
            if (pendingSince > 0 && System.currentTimeMillis() - pendingSince > 8000L && !pendingNotified) {
                pendingNotified = true;
                pendingInstalling = false;
                persistPending();
                ui.postDelayed(new Runnable() {
                    @Override public void run() { diagnoseInstallFail(pkgWanted, fpWanted); }
                }, 300);
                return;
            }
            if (pendingSince > 0 && System.currentTimeMillis() - pendingSince > 180000L) {
                pendingInstalling = false;   // 三分钟还没装上（用户取消 / 安装器被杀），不再纠缠
            }
        }
        // C. v3.8.7 装完即走：从「应用信息」卸载回来后自动接着装
        if (!pendingAutoInstall || pendingPkg == null) {
            refreshPrecheckIfStale();
            return;
        }
        if (signOutBytes == null) {
            // 进程被杀过：签名结果已不在内存，指向已落盘文件让用户直接点开
            pendingAutoInstall = false; pendingNotified = false; pendingGrant = false;
            persistPending();
            toast("上次的签名包在 下载/码仓/私钥/" + outFileName() + "，点开即可安装");
            return;
        }
        if (installedOf(pendingPkg) != null) {
            if (!pendingNotified) {
                pendingNotified = true;
                toast("还没卸载「" + appLabelOf(pendingPkg) + "」，卸完会自动接着装");
            }
            return;
        }
        pendingAutoInstall = false;
        pendingNotified = false;
        dismissModal();
        persistPending();
        toast("✅ 已卸载完成，正在接着装这份签名包…");
        ui.postDelayed(new Runnable() {
            @Override public void run() { if (signOutBytes != null) installNow(); }
        }, 500);
    }

    /**
     * v3.8.26：装完回来没装上时的诊断。
     * 系统安装器是外部 Activity，App 拿不到它的错误码，所以不猜错误码，只把三条真正会拦住安装的
     * 前置条件逐条核对，并把能一键修的那条直接给按钮。
     */
    void diagnoseInstallFail(final String pkg, final String wantFp) {
        if (pkg == null) return;
        boolean canInstall = true;
        try { canInstall = android.os.Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls(); }
        catch (Throwable ignored) { }
        ApkMeta in = null;
        try { in = installedOf(pkg); } catch (Throwable ignored) { }
        String label = appLabelOf(pkg);
        StringBuilder why = new StringBuilder();
        int cause = 0;   // 1=权限 2=签名冲突 3=版本回退 4=未知
        if (!canInstall) {
            cause = 1;
            why.append("① 「安装未知应用」权限被关掉了（有些机型授权页返回后会自动回关）\n");
        }
        if (in != null) {
            boolean same = wantFp != null && in.cert != null && in.cert.equalsIgnoreCase(wantFp);
            if (!same) {
                if (cause == 0) cause = 2;
                why.append("② 本机已装的「").append(label).append("」是另一个签名\n   已装 ").append(in.cert)
                   .append(" / 这份 ").append(wantFp == null ? "?" : wantFp)
                   .append("\n   → 系统一定拒绝覆盖，只能先卸载（会清掉它的数据）\n");
            }
            ApkMeta own = null;
            try {
                if (signOutBytes != null) own = metaOf(signOutBytes);
                else {
                    java.io.File t = new java.io.File(getCacheDir(), "out/" + outNameFor(pkg));
                    if (!t.exists()) {
                        java.io.File dir = new java.io.File(getCacheDir(), "out");
                        java.io.File[] fs = dir.listFiles();
                        if (fs != null) for (java.io.File f2 : fs) {
                            if (f2.getName().toLowerCase(Locale.US).endsWith(".apk")) { t = f2; break; }
                        }
                    }
                    if (t.exists()) own = metaOf(readFile(t));
                }
            } catch (Throwable ignoredOwn) { }
            if (own != null && own.err == null && own.vc >= 0 && in.vc >= 0 && own.vc < in.vc) {
                if (cause == 0) cause = 3;
                why.append("③ 这份是 ").append(own.ver).append("（").append(own.vc)
                   .append("），低于本机已装的 ").append(in.ver).append("（").append(in.vc)
                   .append("），系统会拦版本回退\n");
            }
        }
        if (why.length() == 0) {
            cause = 4;
            why.append("上面三条前置条件都正常，所以不是「装不上」而是「没装成」：\n")
               .append("· 可能是你在安装器里点了取消\n")
               .append("· 也可能被 MIUI 的「频繁安装应用」风控拦下（安全中心里能放行）\n")
               .append("· 产物还在私钥目录里，点「重试安装」会再拉一次安装器\n");
        }
        String causeName = cause == 1 ? "没授权安装未知应用" : cause == 2 ? "签名与已装不一致"
                : cause == 3 ? "版本回退被拦" : "取消或被风控拦下";
        addInstallLog(pkg, outNameFor(pkg + ".apk"), false, causeName);
        final boolean queueMore = installQueue != null && !installQueue.isEmpty();
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final TextView t1 = tv("目标包  " + pkg + "（" + label + "）", 11, C_MUTED);
        body.addView(t1);
        if (in != null) {
            TextView t2 = tv("本机已装  " + in.ver + "（" + in.vc + "）· " + (in.cert == null ? "?" : in.cert), 11, C_MUTED);
            t2.setPadding(0, dp(4), 0, 0);
            body.addView(t2);
        } else {
            TextView t2 = tv("本机已装  没有这个包", 11, C_MUTED);
            t2.setPadding(0, dp(4), 0, 0);
            body.addView(t2);
        }
        final int causeF = cause;
        if (causeF == 1) {
            body.addView(pill("⚙ 去打开「安装未知应用」", true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dismissModal();
                    try {
                        Intent s2 = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        s2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(s2);
                    } catch (Throwable e) { toast("打不开授权页：" + e); }
                }
            }), blockLp());
            body.addView(spacer(8));
        }
        if (causeF == 2) {
            body.addView(pill("🧹 去应用信息卸载旧版", true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dismissModal();
                    try {
                        Intent s2 = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + pkg));
                        s2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(s2);
                    } catch (Throwable e) { toast("打不开应用信息：" + e); }
                }
            }), blockLp());
            body.addView(spacer(8));
        }
        body.addView(pill("📲 重试安装", false, new View.OnClickListener() {
            @Override public void onClick(View v) { dismissModal(); installOutFileByPkg(pkg); }
        }), blockLp());
        modal = shell("⚠ 这份没装上，原因在下面", why.toString(), body, "知道了", 0, new Act() {
            @Override public void run() {
                dismissModal();
                if (queueMore) {
                    installQueueNote = "批量装包：已跳过 1 个";
                    queueMark("没装上");
                    advanceInstallQueue();
                }
            }
        }, null);
        modal.show();
    }

    /** v3.8.28：开始连续装一串产物（逐个拉起，前一个回来自动接下一个） */
    void startInstallQueue(java.util.List<String> names, int total) {
        installQueue = new java.util.ArrayList<String>(names);
        installQueueTotal = total > 0 ? total : installQueue.size();
        installQueueDone = 0;
        installQueueCurrent = null;
        installQueueResults = new java.util.ArrayList<String[]>();
        installQueueNote = "批量装包：0 / " + installQueueTotal;
        advanceInstallQueue();
    }

    /** v3.8.28：取队头装一个；装完回来由 onResume 推下一个。v3.8.29：带 已完成/总数 进度 */
    void advanceInstallQueue() {
        if (installQueue == null || installQueue.isEmpty()) {
            int total = installQueueTotal;
            installQueueTotal = 0; installQueueDone = 0; installQueueCurrent = null;
            if (installQueueNote != null) {
                toast("✅ " + installQueueNote + " 走完了" + (total > 0 ? "（共 " + total + " 个）" : ""));
                installQueueNote = null;
            }
            render(current);
            // v3.8.30：一批装完就给汇总，别让用户自己数哪几个没装上
            if (total > 0) ui.postDelayed(new Runnable() {
                @Override public void run() { showQueueSummary(); }
            }, 500);
            return;
        }
        final String next = installQueue.remove(0);
        installQueueDone++;
        installQueueCurrent = next;
        installQueueNote = "批量装包：" + installQueueDone + " / " + installQueueTotal + " · " + next;
        render(current);
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                toast("📲 第 " + installQueueDone + " / " + installQueueTotal + " 个：" + next);
                installOutFile(next);
            }
        }, 600);
    }

    /** v3.8.30：给队列里「当前这个」盖结果章（装上 / 没装上 / 跳过） */
    void queueMark(String status) {
        if (installQueueCurrent == null) return;
        installQueueResults.add(new String[]{installQueueCurrent, status == null ? "未知" : status});
    }

    /** v3.8.30：一批装完的汇总——装上几个、没装上几个、跳了几个，并能直接导出回执 CSV */
    void showQueueSummary() {
        final java.util.List<String[]> res = installQueueResults;
        if (res == null || res.isEmpty()) return;
        int ok = 0, bad = 0, skip = 0;
        for (String[] r : res) {
            if ("装上".equals(r[1])) ok++;
            else if ("没装上".equals(r[1]) || "未完成".equals(r[1])) bad++;
            else skip++;
        }
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (String[] r : res) {
            if (shown >= 10) { sb.append("… 共 ").append(res.size()).append(" 个\n"); break; }
            sb.append("装上".equals(r[1]) ? "✅ " : ("没装上".equals(r[1]) ? "⚠ " : "⏭ "))
              .append(r[0]).append("  ").append(r[1]).append("\n");
            shown++;
        }
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView t = tv("成功 " + ok + " · 没装上 " + bad + " · 跳过 " + skip, 12,
                bad > 0 ? C_AMBER : C_GREEN_LT);
        body.addView(t);
        TextView d = tv(sb.toString(), 11, C_MUTED);
        d.setPadding(0, dp(6), 0, 0);
        d.setLineSpacing(dp(2), 1f);
        body.addView(d);
        if (bad > 0) {
            TextView tip = tv("没装上的，点记录里那条看「上次没装上」的原因，或去关于页跑一次「一键修复」。", 10, C_MUTED);
            tip.setPadding(0, dp(6), 0, 0);
            tip.setLineSpacing(dp(2), 1f);
            body.addView(tip);
        }
        body.addView(pill("📤 导出安装回执 CSV", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (savedTree() == null) { toast("先授权保存目录，再导出"); return; }
                StringBuilder csv = new StringBuilder("时间,产物,结果\n");
                String stamp0 = timeFull(System.currentTimeMillis());
                for (String[] r : res) {
                    csv.append(stamp0).append(",\"").append(r[0].replace("\"", "'"))
                       .append("\",").append(r[1]).append("\n");
                }
                try {
                    String path = saveTextToFixed("批量装包回执_" + stamp() + ".csv", "text/csv", csv.toString());
                    toast("已导出：" + path);
                } catch (Throwable e) { errDialog("导出失败", String.valueOf(e.getMessage())); }
            }
        }), blockLp());
        installQueueResults = new java.util.ArrayList<String[]>();
        shell("📲 这一批装完了", null, body, "知道了", 0, new Act() {
            @Override public void run() { dismissModal(); }
        }, null).show();
    }

    /** v3.8.29：批量装包进度条（常驻页顶，可中止剩余） */
    View queueBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(8), dp(10), dp(8));
        bar.setBackground(bg(C_CARD2, dp(12), C_GREEN_LT, dp(1)));
        String cur = installQueueCurrent == null ? "" : " · 当前 " + installQueueCurrent;
        TextView t = tv("📲 批量装包 " + installQueueDone + " / " + installQueueTotal + cur
                + (installQueue.isEmpty() ? " · 收尾中" : " · 还剩 " + installQueue.size()), 11, C_GREEN_LT);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        bar.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView stop = pill("⏹ 停止剩余", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                int left = installQueue == null ? 0 : installQueue.size();
                queueMark("未完成");
                if (installQueue != null) {
                    for (String sk : installQueue) installQueueResults.add(new String[]{sk, "跳过"});
                    installQueue.clear();
                }
                int totalWas = installQueueTotal;
                installQueueTotal = 0; installQueueDone = 0; installQueueCurrent = null;
                installQueueNote = null;
                toast(left > 0 ? "已停止，剩下 " + left + " 个没装" : "已停止队列");
                render(current);
                if (totalWas > 0) ui.postDelayed(new Runnable() {
                    @Override public void run() { showQueueSummary(); }
                }, 400);
            }
        });
        stop.setTextSize(11);
        stop.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
        slp.leftMargin = dp(8);
        bar.addView(stop, slp);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(16), dp(8), dp(16), 0);
        wrap.addView(bar);
        return wrap;
    }

    /** v3.8.26：按包名找回产物再装（诊断弹窗的「重试安装」用） */
    void installOutFileByPkg(String pkg) {
        String want = null;
        try { for (String[] o : listOutFiles()) if (o[0].toLowerCase(Locale.US).endsWith(".apk")) want = o[0]; } catch (Throwable ignored) { }
        if (want == null) { toast("产物目录里没有 APK 了，去「签名 APK」重签一份"); return; }
        installOutFile(want);
    }

    byte[] readFile(java.io.File f) {
        try {
            java.io.FileInputStream is = new java.io.FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int r = is.read(buf, off, buf.length - off);
                if (r <= 0) break;
                off += r;
            }
            is.close();
            return buf;
        } catch (Throwable t) { return null; }
    }

    /** v3.8.11：从安装器/应用信息页回来后，若「本机已装」的签名变了，预检行要跟着更新 */
    void refreshPrecheckIfStale() { refreshPrecheckIfStale(0); }

    void refreshPrecheckIfStale(final int attempt) {
        if (signOutBytes == null || current != PAGE_SIGN) return;
        ApkMeta t;
        try { t = metaOf(signOutBytes); } catch (Throwable e) { return; }
        if (t == null || t.err != null) return;
        ApkMeta in = installedOf(t.pkg);
        String nowFp = in == null ? null : in.cert;
        boolean same = (nowFp == null && precheckInstFp == null)
                || (nowFp != null && nowFp.equalsIgnoreCase(precheckInstFp));
        if (same) return;
        // v3.8.12：刚装完时包管理器可能还没刷新，先重试两次再下结论
        if (nowFp == null && precheckInstFp != null && attempt < 2) {
            ui.postDelayed(new Runnable() {
                @Override public void run() { refreshPrecheckIfStale(attempt + 1); }
            }, 1200);
            return;
        }
        precheckInstFp = nowFp;
        syncInstalledPill();
        try { signPrecheck = metaLine(signOutBytes); } catch (Throwable ignored) { }
        render(current);
    }

    /**
     * v3.8.18：唯一的「打开目标 App」判定口。
     * 之前只在 refreshPrecheckIfStale（onResume 路径）里回填 installedPkg，
     * 于是签完当场即使本机已装且签名一致，结果卡也不出「打开 App」。
     * 现在 doSign / 批量 / onResume 全走这里，语义统一。
     */
    void syncInstalledPill() {
        String pkg = null;
        try {
            if (signOutBytes != null) {
                ApkMeta own = metaOf(signOutBytes);
                if (own != null && own.err == null && own.pkg != null && own.cert != null) {
                    ApkMeta in = installedOf(own.pkg);
                    if (in != null && in.err == null && in.cert != null
                            && own.cert.equalsIgnoreCase(in.cert)) pkg = own.pkg;
                }
            }
        } catch (Throwable ignored) { }
        installedPkg = pkg;
    }

    /** v3.8.18：本机已装证书与刚签产物是否一致（false = 必须先卸载） */
    boolean signedMatchesInstalled() {
        try {
            if (signOutBytes == null) return false;
            ApkMeta own = metaOf(signOutBytes);
            if (own == null || own.err != null || own.pkg == null || own.cert == null) return true;
            ApkMeta in = installedOf(own.pkg);
            if (in == null || in.err != null || in.cert == null) return true;
            return own.cert.equalsIgnoreCase(in.cert);
        } catch (Throwable t) { return true; }
    }

    // ============================================================
    // 系统文件选择器返回：导入 / 导出 / 选 APK / 选签名源 / 存签名结果 / 存说明
    // （v2.0.5 补齐：此前只 startActivityForResult 却没有任何接收方，
    //   四个入口点了都静默回到列表）
    // ============================================================
    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        // v3.8.13⑤：批量签名多选时不走 data.getData()，先看 clipData
        if (res == RESULT_OK && req == REQ_SIGN_SRC_MULTI && data != null && data.getClipData() != null) {
            onBatchPicked(data.getClipData());
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_IMPORT) {
            onImportPicked(uri);
        } else if (req == REQ_APK) {
            onApkPicked(uri);
        } else if (req == REQ_SIGN_SRC) {
            onSignSrcPicked(uri);
        } else if (req == REQ_EXPORT) {
            try {
                byte[] all = exportP12();
                writeAll(uri, all);
                toast("\u2705 已导出 " + all.length + " B");
            } catch (final Throwable t) {
                errDialog("导出失败", String.valueOf(t.getMessage()));
            }
        } else if (req == REQ_NOTE) {
            try {
                writeAll(uri, noteText().getBytes("UTF-8"));
                toast("\u2705 说明已保存");
            } catch (final Throwable t) {
                errDialog("保存失败", String.valueOf(t.getMessage()));
            }
        } else if (req == REQ_BUNDLE) {
            try {
                byte[] z = buildBundleZip();
                writeAll(uri, z);
                toast("\u2705 整包已导出 " + fmtSize(z.length));
            } catch (final Throwable t) {
                errDialog("导出失败", String.valueOf(t.getMessage()));
            }
        } else if (req == REQ_REG_APK) {
            onRegApkPicked(uri);
        } else if (req == REQ_SAVE_TREE) {
            onSaveTreePicked(uri, data.getFlags());
        } else if (req == REQ_SIGN_SAVE) {
            if (signOutBytes == null) { toast("没有可保存的签名结果"); return; }
            try {
                writeAll(uri, signOutBytes);
                String sn = "signed.apk";
                try { sn = android.provider.DocumentsContract.getDocumentId(uri); } catch (Throwable ignored) { }
                toast("\u2705 已保存；在文件管理的「下载 / Download」里找 *-signed.apk，点开即可安装");
            } catch (final Throwable t) {
                errDialog("保存失败", String.valueOf(t.getMessage()));
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (drawerOpen) { closeDrawer(); return; }
        if (current != PAGE_KEY) { render(PAGE_KEY); return; }
        super.onBackPressed();
    }

    // ============================================================
    // 页面调度
    // ============================================================

    void render(int page) {
        current = page;
        if (histFilter == null) histFilter = prefs().getString("histFilter", "");
        // v3.8.26：按钥匙筛也持久化（空串=不筛）
        if (histKeyFp == null) { histKeyFp = prefs().getString("histKeyFp", ""); }
        // v3.8.30：安装状态筛也持久化
        if (!histInstLoaded) {
            if (histInst == null) histInst = prefs().getString("histInst", "");
            // v3.8.33：排序也持久化
            histSort = prefs().getInt("histSort", 0);
            histSortAsc = prefs().getBoolean("histSortAsc", false);
            histInstLoaded = true;
        }
        if (page == PAGE_ENTRY) {
            titleView.setText(entryTarget == null ? "条目详情" : entryTarget);
        } else if (page == PAGE_DETAIL) {
            String t;
            if (detailTarget == null) {
                t = vault.alias();
            } else {
                String[] kp = vault.readKeystoreEntry(detailTarget);
                t = kp == null ? "密钥详情" : kp[2];
            }
            titleView.setText(t);
        } else {
            titleView.setText(TITLES[page]);
        }
        host.removeAllViews();
        View v;
        switch (page) {
            case PAGE_GEN:    v = buildGenPage();    break;
            case PAGE_VAULT:  v = buildVaultPage();  break;
            case PAGE_VERIFY: v = buildVerifyPage(); break;
            case PAGE_SIGN:   v = buildSignPage();   break;
            case PAGE_BACKUP: v = buildBackupPage(); break;
            case PAGE_ABOUT:  v = buildAboutPage();  break;
            case PAGE_DETAIL: v = buildKeyDetailPage(); break;
            case PAGE_ENTRY:  v = buildEntryDetailPage(); break;
            case PAGE_HISTORY: v = buildHistoryPage(); break;
            case PAGE_LOG:     v = buildSignLogPage(); break;
            case PAGE_AUDIT:   v = buildAuditPage(); break;
            case PAGE_INSTLOG: v = buildInstLogPage(); break;
            default:          v = buildKeyPage();    break;
        }
        if (installQueueTotal > 0) {
            host.addView(queueBar(), new ScrollView.LayoutParams(MATCH, WRAP));
        }
        host.addView(v, new ScrollView.LayoutParams(MATCH, WRAP));
        host.post(new Runnable() {
            @Override public void run() { host.scrollTo(0, 0); }
        });
        closeDrawer();
    }

    LinearLayout pageBox() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(12), dp(16), dp(32));
        return p;
    }

    // ============================================================
    // 页 1：我的密钥
    // ============================================================

    TextView groupTitle(String s) {
        TextView t = tv(s, 11, C_MUTED);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.04f);
        t.setPadding(dp(4), dp(12), dp(4), dp(6));
        return t;
    }

    /** 列表里的一行：别名 + 小徽章 + ›，整行可点 */
    View keyRow(String alias, String badge, boolean cur, View.OnClickListener l) {
        return keyRow(alias, badge, cur, l, null);
    }

    /** 同上，右侧多一颗「复制」胶囊：不进详情页就能取内容 */
    View keyRow(String alias, String badge, boolean cur, View.OnClickListener l,
                View.OnClickListener quickCopy) {
        return keyRow(alias, badge, cur, l, quickCopy, "复制");
    }

    /** v3.8.26：右侧快胶囊文字可定制（保险箱里放「✍ 签」，一步跳到签名页并选中这把） */
    View keyRow(String alias, String badge, boolean cur, View.OnClickListener l,
                View.OnClickListener quickCopy, String quickText) {
        LinearLayout c = card();
        c.setPadding(dp(16), 0, dp(14), 0);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(15), 0, dp(15));

        TextView nm = tv((cur ? "● " : "") + alias, 15, C_TEXT);
        nm.setTypeface(Typeface.DEFAULT_BOLD);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (cur) nm.setTextColor(C_GREEN_LT);
        row.addView(nm, new LinearLayout.LayoutParams(0, WRAP, 1f));

        if (badge != null && badge.length() > 0) {
            TextView b = tv(badge, 10, cur ? C_GREEN_LT : C_MUTED);
            b.setPadding(dp(8), dp(3), dp(8), dp(3));
            b.setBackground(cur
                    ? bg(0x1F3FB950, dp(9), C_GREEN_LT, 1)
                    : bg(0x00000000, dp(9), C_BORDER, 1));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(WRAP, WRAP);
            blp.rightMargin = dp(10);
            row.addView(b, blp);
        }

        if (quickCopy != null) {
            TextView cp = tv(quickText == null ? "复制" : quickText, 11, C_GREEN_LT);
            cp.setPadding(dp(10), dp(4), dp(10), dp(4));
            cp.setBackground(bg(0x1F3FB950, dp(9), C_GREEN_LT, 1));
            cp.setClickable(true);
            cp.setOnClickListener(quickCopy);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(WRAP, WRAP);
            clp.rightMargin = dp(8);
            row.addView(cp, clp);
        }

        TextView ar = tv("›", 18, C_MUTED);
        row.addView(ar);

        c.addView(row);
        c.setOnClickListener(l);
        c.setClickable(true);
        return c;
    }

    View buildKeyPage() {
        LinearLayout p = pageBox();

        if (!vault.hasKeystore()) {
            TextView d0 = tv("点一行看这把密钥的全部信息；右边胶囊是位数或指纹。", 11, C_MUTED);
            d0.setPadding(dp(4), 0, dp(4), dp(6));
            d0.setLineSpacing(dp(3), 1f);
            p.addView(d0);
            LinearLayout empty = card();
            TextView ic = tv("🗝", 34, C_MUTED);
            ic.setGravity(Gravity.CENTER);
            empty.addView(ic);
            TextView t = tv("还没有密钥", 16, C_TEXT);
            t.setGravity(Gravity.CENTER);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setPadding(0, dp(10), 0, dp(6));
            empty.addView(t);
            TextView d = tv("点下面按钮生成一把，或从抽屉里导入已有的 keystore", 12, C_MUTED);
            d.setGravity(Gravity.CENTER);
            d.setLineSpacing(dp(3), 1f);
            empty.addView(d);
            p.addView(empty, cardLp());

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(14), 0, 0);
            row.addView(pill("⚡ 生成新密钥", true, new View.OnClickListener() {
                @Override public void onClick(View v) { render(PAGE_GEN); }
            }), new LinearLayout.LayoutParams(0, dp(46), 1f));
            row.addView(new View(this), new LinearLayout.LayoutParams(dp(10), dp(46)));
            row.addView(pill("📥 导入", false, new View.OnClickListener() {
                @Override public void onClick(View v) { startImport(); }
            }), new LinearLayout.LayoutParams(0, dp(46), 1f));
            p.addView(row);

            List<Vault.Entry> onlyHist = archivedExceptCurrent();
            if (!onlyHist.isEmpty()) p.addView(historyRows(onlyHist), new LinearLayout.LayoutParams(MATCH, WRAP));
            return p;
        }

        final String alias = vault.meta("alias", "macang");
        int bits = vault.metaInt("bits", 0);
        String sha256 = vault.meta("sha256", "");

        TextView d = tv("点一行看这把密钥的全部信息；右边胶囊是位数或指纹。", 11, C_MUTED);
        d.setPadding(dp(4), 0, dp(4), dp(6));
        d.setLineSpacing(dp(3), 1f);
        p.addView(d);

        final boolean locked = currentLockedInVault();
        p.addView(groupTitle(locked ? "当前密钥 · 已锁进保险箱" : "当前密钥 · 未锁进保险箱"));
        p.addView(keyRow(alias, (bits > 0 ? bits + " 位" : "RSA") + (locked ? " · 🔒" : ""), true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                detailTarget = null;
                render(PAGE_DETAIL);
            }
        }), cardLp());

        List<Vault.Entry> others = archivedExceptCurrent();
        p.addView(historyRows(others), new LinearLayout.LayoutParams(MATCH, WRAP));
        if (others.isEmpty()) {
            LinearLayout e = card();
            TextView et = tv(locked
                    ? "当前这把已经锁进保险箱了：到「口令保险箱」点它的别名，就是这把私钥的全部内容。以后换新密钥时，旧的那把会自动归档到这里。"
                    : "还没有归档的密钥。以后换新密钥时，旧的那把会自动存到这里。点「口令保险箱 → 🔑 存入当前密钥」也能现在锁一份进去。", 12, C_MUTED);
            et.setLineSpacing(dp(3), 1f);
            e.addView(et);
            p.addView(e, cardLp());
        }

        // 底部操作
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.VERTICAL);
        acts.setPadding(0, dp(18), 0, 0);
        acts.addView(pill("⚡ 生成新密钥", true, new View.OnClickListener() {
            @Override public void onClick(View v) { render(PAGE_GEN); }
        }), blockLp());
        acts.addView(spacer(10));
        acts.addView(pill("📥 导入 keystore", false, new View.OnClickListener() {
            @Override public void onClick(View v) { startImport(); }
        }), blockLp());
        p.addView(acts);

        TextView warn = tv("换新密钥后，已安装的旧包无法覆盖升级，只能卸载重装。旧密钥会自动留档在保险箱里。", 11, C_AMBER);
        warn.setPadding(dp(4), dp(14), dp(4), 0);
        warn.setLineSpacing(dp(3), 1f);
        p.addView(warn);
        p.addView(footNote("全部密钥用 Android Keystore 的 AES-256-GCM 加密，卸载即失效。"));

        return p;
    }

    /** 保险箱里的密钥条目，排除「就是当前这把」的那条，避免同一把密钥在页面上出现两行 */
    List<Vault.Entry> archivedExceptCurrent() {
        String cur = vault.meta("sha256", "");
        List<Vault.Entry> out = new java.util.ArrayList<Vault.Entry>();
        for (Vault.Entry en : vault.keystoreEntries()) {
            String[] kp = en.value.split("\\|", 5);
            String kf = kp.length > 3 ? kp[3] : "";
            if (cur.length() > 0 && kf.equalsIgnoreCase(cur)) continue;
            out.add(en);
        }
        return out;
    }

    /** 当前密钥是否已经锁进保险箱 */
    boolean currentLockedInVault() {
        String cur = vault.meta("sha256", "");
        if (cur.length() == 0) return false;
        for (Vault.Entry en : vault.keystoreEntries()) {
            String[] kp = en.value.split("\\|", 5);
            String kf = kp.length > 3 ? kp[3] : "";
            if (kf.equalsIgnoreCase(cur)) return true;
        }
        return false;
    }

    /** 保险箱密钥列表：每行只露别名，点进去看详情 */
    View historyRows(List<Vault.Entry> others) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        String curSha = vault.meta("sha256", "");
        box.addView(groupTitle("保险箱里可换用的密钥 · " + others.size() + " 把"));
        for (final Vault.Entry en : others) {
            String[] kp = en.value.split("\\|", 5);
            String ka = kp.length > 2 ? kp[2] : "?";
            String kf = kp.length > 3 ? kp[3] : "";
            String shortFp = kf.length() > 17 ? kf.substring(0, 17) : kf;
            final boolean isCur = kf.length() > 0 && kf.equalsIgnoreCase(curSha);
            LinearLayout.LayoutParams lp = cardLp();
            lp.topMargin = dp(6);
            box.addView(keyRow(ka, isCur ? "当前" : shortFp, isCur, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    detailTarget = en.name;
                    detailFrom = PAGE_KEY;
                    render(PAGE_DETAIL);
                }
            }), lp);
        }
        return box;
    }

    View spacer(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(h)));
        return v;
    }

    // ============================================================
    // 子页：单把密钥的详情
    // ============================================================

    /**
     * 密钥详情：当前密钥与保险箱条目共用同一套模板。
     * 面包屑按来源页回跳，内容项一一对齐，不再出现「条目详情比当前密钥少一半」的情况。
     */
    View buildKeyDetailPage() {
        LinearLayout p = pageBox();
        final int from = detailFrom;
        final boolean cur = detailTarget == null;

        TextView back = linkBtn(from == PAGE_VAULT ? "‹ 返回保险箱" : "‹ 返回密钥列表",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { render(from); }
                });
        back.setPadding(dp(2), 0, 0, dp(6));
        p.addView(back);

        // ---------- 取数据 ----------
        String alias, alg, dn, serial, sha256, sha1, pw;
        int bits, size;
        long nb, na;
        boolean isCurrentOne;

        if (cur) {
            if (!vault.hasKeystore()) {
                LinearLayout e = card();
                e.addView(tv("本机还没有密钥。", 13, C_AMBER));
                p.addView(e, cardLp());
                return p;
            }
            alias  = vault.meta("alias", "macang");
            alg    = vault.meta("sigAlg", "");
            bits   = vault.metaInt("bits", 0);
            dn     = vault.meta("dn", "");
            serial = vault.meta("serial", "");
            sha256 = vault.meta("sha256", "");
            sha1   = vault.meta("sha1", "");
            size   = vault.metaInt("size", 0);
            nb     = vault.metaLong("notBefore", 0);
            na     = vault.metaLong("notAfter", 0);
            pw     = vault.password();
            isCurrentOne = true;
        } else {
            final String[] kp = vault.readKeystoreEntry(detailTarget);
            if (kp == null) {
                LinearLayout e = card();
                e.addView(tv("这条条目已经不存在了。", 13, C_AMBER));
                p.addView(e, cardLp());
                return p;
            }
            X509Gen.Result r = inspectEntry(detailTarget, kp);
            alias  = kp[2];
            pw     = kp[1];
            sha256 = kp[3];
            dn     = kp[4];
            if (r != null) {
                alg = r.sigAlg; bits = r.bits; nb = r.notBefore; na = r.notAfter;
                serial = r.serialHex(); size = r.pkcs12 == null ? 0 : r.pkcs12.length;
                if (r.certificateDer != null) {
                    sha256 = r.fingerprintSha256();
                    sha1 = r.fingerprintSha1();
                } else sha1 = "";
            } else {
                alg = ""; bits = 0; nb = 0; na = 0; serial = ""; size = 0; sha1 = "";
            }
            isCurrentOne = sha256.length() > 0 && sha256.equalsIgnoreCase(vault.meta("sha256", ""));
        }
        final String fAlias = alias, fSha256 = sha256, fPw = pw;

        // ---------- 证书信息 ----------
        LinearLayout info = card();
        info.addView(sectionTitle(cur ? "证书信息" : "证书信息 · 保险箱条目"));
        info.addView(kv("别名", alias));
        info.addView(kv("算法", (alg.length() > 0 ? alg : "—") + " · RSA " + (bits > 0 ? bits : 0)));
        info.addView(kv("有效期", fmtDate(nb) + " → " + fmtDate(na)));
        if (dn.length() > 0) info.addView(kv("主体 DN", dn));
        info.addView(kv("序列号", serial.length() > 0 ? serial : "—"));
        info.addView(kv("文件", (size > 0 ? size : 0) + " B · PKCS#12"));
        if (isCurrentOne) info.addView(kv("状态", "正在使用"));
        p.addView(info, cardLp());

        // ---------- 指纹 ----------
        LinearLayout fp = card();
        fp.addView(sectionTitle("SHA-256 指纹"));
        fp.addView(monoText(sha256));
        fp.addView(linkBtn("📋 复制 SHA-256", new View.OnClickListener() {
            @Override public void onClick(View v) { copy(fSha256); toast("已复制 SHA-256 指纹"); }
        }));
        if (sha1 != null && sha1.length() > 0) {
            fp.addView(subHeadLocal("SHA-1 指纹"));
            fp.addView(monoText(sha1));
        }
        p.addView(fp, cardLp());

        // ---------- 已发布的包（锁在这把私钥的详情里） ----------
        {
            final String keySha = sha256;
            seedKnownReleases(keySha);
            List<String> rel = releaseRecords(keySha);
            LinearLayout rc = card();
            rc.addView(sectionTitle(rel.isEmpty() ? "已发布的包" : "已发布的包 · " + rel.size() + " 个"));
            TextView rd = tv("用这把钥匙签出来的官方包，全部锁在这里：点一行看大小、指纹与下载地址。",
                    11, C_MUTED);
            rd.setLineSpacing(dp(3), 1f);
            rd.setPadding(0, 0, 0, dp(8));
            rc.addView(rd);
            if (rel.isEmpty()) {
                rc.addView(tv("还没用这把钥匙签过包。到「🔏 用这把签名 APK」签一次，这里就会自动记下来。",
                        12, C_MUTED));
            } else {
                // v3.5.0：按版本号新的在上；默认只列 6 条，多的收进「展开全部」
                List<String> sorted = new java.util.ArrayList<String>(rel);
                java.util.Collections.sort(sorted, new java.util.Comparator<String>() {
                    @Override public int compare(String a, String b) {
                        String[] fa = a.split("\\|", 6);
                        String[] fb = b.split("\\|", 6);
                        String na = fa.length > 1 ? fa[1] : "";
                        String nb = fb.length > 1 ? fb[1] : "";
                        int c = cmpVer(nb, na);            // 新的在前
                        if (c != 0) return c;
                        return na.compareToIgnoreCase(nb);
                    }
                });
                int shown = relExpanded || sorted.size() <= 6 ? sorted.size() : 6;
                for (int idx = 0; idx < shown; idx++) {
                    String line = sorted.get(idx);
                    String[] f = line.split("\\|", 6);
                    if (f.length < 4) continue;
                    final String nm = f[1];
                    final String sz = f[2];
                    final String apkSha = f[3];
                    final String t = f.length > 4 ? f[4] : "0";
                    final String url = f.length > 5 ? f[5] : "";
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(0, dp(10), 0, dp(10));
                    LinearLayout t1 = new LinearLayout(this);
                    t1.setOrientation(LinearLayout.HORIZONTAL);
                    t1.setGravity(Gravity.CENTER_VERTICAL);
                    TextView n1 = tv(nm, 14, C_TEXT);
                    n1.setTypeface(Typeface.DEFAULT_BOLD);
                    n1.setSingleLine(true);
                    n1.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    t1.addView(n1, new LinearLayout.LayoutParams(0, WRAP, 1f));
                    TextView ar2 = tv("›", 18, C_MUTED);
                    t1.addView(ar2);
                    row.addView(t1);
                    long szL = 0, tL = 0;
                    try { szL = Long.parseLong(sz.length() > 0 ? sz : "0"); } catch (Throwable ignored) { }
                    try { tL = Long.parseLong(t.length() > 0 ? t : "0"); } catch (Throwable ignored) { }
                    String sub = fmtSize(szL) + " · " + fmtDate(tL)
                            + (url.length() > 0 ? " · 有下载地址" : "");
                    TextView n2 = tv(sub, 11, C_MUTED);
                    n2.setPadding(0, dp(3), 0, 0);
                    row.addView(n2);
                    if (apkSha.length() >= 16) {
                        // v3.7.0：列表只放短码，完整 64 位在点开的弹窗里（原来整串挤在小字号里贴边）
                        TextView fpv = monoText("sha " + apkSha.substring(0, 16) + "…");
                        fpv.setTextSize(11);
                        row.addView(fpv);
                    } else {
                        TextView fpv = tv("缺指纹 · 点开可补", 11, C_MUTED);
                        row.addView(fpv);
                    }
                    row.setClickable(true);
                    row.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            showReleaseDialog(keySha, nm, sz, apkSha, t, url);
                        }
                    });
                    rc.addView(row);
                    if (idx != shown - 1) {
                        View ln = new View(MainActivity.this);
                        ln.setBackgroundColor(C_BORDER);
                        rc.addView(ln, new LinearLayout.LayoutParams(-1, dp(1)));
                    }
                }
                if (sorted.size() > 6) {
                    rc.addView(linkBtn(relExpanded
                                    ? "收起（只看最近 6 个）"
                                    : "展开全部 " + sorted.size() + " 个 ›",
                            new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    relExpanded = !relExpanded;
                                    detailCache.clear();
                                    render(PAGE_DETAIL);
                                }
                            }));
                }
            }
            rc.addView(linkBtn("＋ 登记已发布的包（选 APK 自动读）", new View.OnClickListener() {
                @Override public void onClick(View v) { startRegisterRelease(keySha); }
            }));
            rc.addView(linkBtn("📥 粘贴清单批量登记", new View.OnClickListener() {
                @Override public void onClick(View v) { importReleasesPaste(keySha); }
            }));
            if (!rel.isEmpty()) {
                rc.addView(linkBtn("📋 复制全部清单", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        copy(releaseInventory(keySha));
                        toast("清单已复制（" + releaseRecords(keySha).size() + " 条）");
                    }
                }));
                // v3.6.0：缺指纹的老包能补，装了哪个版本能核对
                String missName = firstMissingSha(keySha);
                if (missName != null) {
                    final String mn = missName;
                    rc.addView(linkBtn("🔎 给「" + mn + "」补指纹（选 APK 自动读）", new View.OnClickListener() {
                        @Override public void onClick(View v) { fixMissingSha(keySha, mn); }
                    }));
                }
                rc.addView(linkBtn("✓ 核对本机装的码仓是不是这把钥匙签的", new View.OnClickListener() {
                    @Override public void onClick(View v) { checkInstalledApk(keySha); }
                }));
            }
            p.addView(rc, cardLp());
        }

        // ---------- v3.8.21：这把钥匙签过什么（按日志反查） ----------
        String logAlias = cur ? "本机当前密钥" : "保险箱·" + alias;
        java.util.List<String> mine = new java.util.ArrayList<String>();
        String rawLog = prefs().getString("signlog", "");
        for (String l : rawLog.split("\n")) {
            String[] lf = l.split("\\|", 6);
            if (lf.length < 4) continue;
            String a0 = lf[1];
            if (a0.equals(logAlias) || (!cur && a0.contains(alias))) mine.add(l);
        }
        if (!mine.isEmpty()) {
            LinearLayout sc = card();
            sc.addView(sectionTitle("这把钥匙签过的包（最近 10 条）"));
            TextView cntS = tv("共 " + mine.size() + " 条记录（本机日志，最多 300 条）", 11, C_MUTED);
            cntS.setPadding(0, 0, 0, dp(6));
            sc.addView(cntS);
            int si = 0;
            for (final String one : mine) {
                String[] f3 = one.split("\\|", 6);
                if (f3.length < 4) continue;
                if (si >= 10) break;
                long ts3 = 0;
                try { ts3 = Long.parseLong(f3[0]); } catch (Throwable ignoredTs3) { }
                boolean ok3 = !(f3.length > 4 && "0".equals(f3[4]));
                TextView r = tv((ok3 ? "✅ " : "❌ ") + timeFull(ts3) + "  " + f3[2] + "  →  " + f3[3],
                        11, ok3 ? C_MUTED : C_RED);
                r.setPadding(0, dp(4), 0, dp(4));
                r.setLineSpacing(dp(2), 1f);
                r.setClickable(true);
                final String rowTxt = (ok3 ? "成功 " : "失败 ") + timeFull(ts3) + "\t" + f3[2]
                        + "\t/sdcard/Download/码仓/私钥/" + f3[3];
                r.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { copyText(rowTxt); }
                });
                sc.addView(r);
                si++;
            }
            sc.addView(linkBtn("查看全部日志 ›", new View.OnClickListener() {
                @Override public void onClick(View v) { logFilter = fAlias; render(PAGE_LOG); }
            }));
            p.addView(sc, cardLp());
        }

        // ---------- 口令 ----------
        LinearLayout pwc = card();
        pwc.addView(sectionTitle("密钥库口令"));
        LinearLayout pwRow = new LinearLayout(this);
        pwRow.setOrientation(LinearLayout.HORIZONTAL);
        pwRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView pwv = tv("••••••••••••", 15, C_TEXT);
        pwv.setTypeface(Typeface.MONOSPACE);
        pwRow.addView(pwv, new LinearLayout.LayoutParams(0, WRAP, 1f));
        pwc.addView(pwRow);
        final boolean[] shown = {false};
        pwc.addView(linkBtn("👁 显示 / 隐藏", new View.OnClickListener() {
            @Override public void onClick(View v) {
                shown[0] = !shown[0];
                pwv.setText(shown[0] ? fPw : "••••••••••••");
            }
        }));
        pwc.addView(linkBtn("📋 复制口令", new View.OnClickListener() {
            @Override public void onClick(View v) { copy(fPw); toast("口令已复制"); }
        }));
        p.addView(pwc, cardLp());

        // ---------- 动作 ----------
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.VERTICAL);
        acts.setPadding(0, dp(4), 0, 0);
        acts.addView(pill("🔏 用这把签名 APK", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                signKeySource = cur ? null : detailTarget;
                signOutBytes = null; signOutFp = null; signOutInfo = null; signPrecheck = null; signPrecheck = null;
                if (signKeySource != null) exportTarget = null;
                render(PAGE_SIGN);
            }
        }), blockLp());
        acts.addView(spacer(10));
        acts.addView(pill("📤 导出 .keystore", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                exportTarget = cur ? null : detailTarget;
                doExport();
            }
        }), blockLp());
        acts.addView(spacer(10));
        acts.addView(pill("📄 导出说明 .txt", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                exportTarget = cur ? null : detailTarget;
                doExportNote();
            }
        }), blockLp());
        if (cur) {
            acts.addView(spacer(10));
            acts.addView(pill("🔑 存一份到保险箱", false, new View.OnClickListener() {
                @Override public void onClick(View v) { saveCurrentKeyToVault(); }
            }), blockLp());
        } else if (!isCurrentOne) {
            acts.addView(spacer(10));
            acts.addView(pill("⤵️ 设为当前密钥", false, new View.OnClickListener() {
                @Override public void onClick(View v) { restoreKeyFromVault(detailTarget); }
            }), blockLp());
        }
        if (!cur) {
            acts.addView(spacer(10));
            acts.addView(pillDanger("🗑 从保险箱删除", new View.OnClickListener() {
                @Override public void onClick(View v) { confirmDelete(detailTarget); }
            }), blockLp());
        }
        p.addView(acts);

        if (!cur && isCurrentOne) {
            TextView note = tv("这就是当前正在用的那把。", 11, C_MUTED);
            note.setPadding(dp(4), dp(10), dp(4), 0);
            p.addView(note);
        }
        p.addView(footNote("私钥只存在本机，用 Android Keystore 加密，不联网、不上传。"));

        return p;
    }

    /** 解析保险箱条目的 PKCS#12（带缓存，避免每次进详情都重新解一遍） */
    X509Gen.Result inspectEntry(String name, String[] kp) {
        X509Gen.Result cached = detailCache.get(name);
        if (cached != null) return cached;
        try {
            byte[] p12 = Base64.decode(kp[0], Base64.NO_WRAP);
            X509Gen.Result r = X509Gen.inspect(p12, kp[1], kp[2]);
            r.pkcs12 = p12;
            r.password = kp[1];
            detailCache.put(name, r);
            return r;
        } catch (Throwable t) {
            return null;
        }
    }

    TextView subHeadLocal(String s) {
        TextView t = tv(s, 11, C_MUTED);
        t.setPadding(0, dp(14), 0, dp(4));
        return t;
    }

    // ============================================================
    // 页 2：生成新密钥
    // ============================================================

    View buildGenPage() {
        LinearLayout p = pageBox();

        LinearLayout intro = card();
        intro.addView(sectionTitle("自签名发布证书"));
        TextView d = tv("在手机本地生成 RSA 密钥对与 X.509 v3 自签名证书，打包成 PKCS#12。"
                + "生成过程不联网，私钥只留在本机。", 12, C_MUTED);
        d.setLineSpacing(dp(4), 1f);
        intro.addView(d);
        p.addView(intro, cardLp());

        LinearLayout basic = card();
        basic.addView(sectionTitle("基本"));

        basic.addView(label("别名 alias"));
        fAlias = input("macang", "macang");
        basic.addView(fAlias, inputLp());
        TextView aliasHint = tv("别名是证书内部名，建议英文/数字（keytool 与 CI 命令行对中文别名容易乱码）；"
                + "界面上显示的名字可以随时改成中文。", 11, C_MUTED);
        aliasHint.setLineSpacing(dp(3), 1f);
        aliasHint.setPadding(0, 0, 0, dp(6));
        basic.addView(aliasHint);

        basic.addView(label("RSA 位数"));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(2), 0, dp(6));
        bitsChip = chip("2048", selBits == 2048, new View.OnClickListener() {
            @Override public void onClick(View v) { selBits = 2048; refreshChips(); }
        });
        chips.addView(bitsChip, chipLp());
        View sp1 = new View(this); chips.addView(sp1, chipGap());
        TextView c3072 = chip("3072", selBits == 3072, new View.OnClickListener() {
            @Override public void onClick(View v) { selBits = 3072; refreshChips(); }
        });
        chips.addView(c3072, chipLp());
        View sp2 = new View(this); chips.addView(sp2, chipGap());
        TextView c4096 = chip("4096", selBits == 4096, new View.OnClickListener() {
            @Override public void onClick(View v) { selBits = 4096; refreshChips(); }
        });
        chips.addView(c4096, chipLp());
        basic.addView(chips);

        basic.addView(label("签名摘要"));
        LinearLayout algs = new LinearLayout(this);
        algs.setOrientation(LinearLayout.HORIZONTAL);
        algs.setPadding(0, dp(2), 0, dp(6));
        sha256Chip = chip("SHA-256", selAlg.equals(X509Gen.ALG_SHA256_RSA), new View.OnClickListener() {
            @Override public void onClick(View v) { selAlg = X509Gen.ALG_SHA256_RSA; refreshChips(); }
        });
        algs.addView(sha256Chip, chipLp());
        View sp3 = new View(this); algs.addView(sp3, chipGap());
        sha384Chip = chip("SHA-384", selAlg.equals(X509Gen.ALG_SHA384_RSA), new View.OnClickListener() {
            @Override public void onClick(View v) { selAlg = X509Gen.ALG_SHA384_RSA; refreshChips(); }
        });
        algs.addView(sha384Chip, chipLp());
        basic.addView(algs);

        basic.addView(label("有效期（年）"));
        fYears = input("25", "25");
        fYears.setInputType(InputType.TYPE_CLASS_NUMBER);
        basic.addView(fYears, inputLp());
        p.addView(basic, cardLp());

        LinearLayout nameCard = card();
        nameCard.addView(sectionTitle("证书主体（DN）"));
        nameCard.addView(label("CN 通用名"));
        fCN = input("MaCang", "MaCang"); nameCard.addView(fCN, inputLp());
        nameCard.addView(label("OU 组织单位"));
        fOU = input("Release", "Release"); nameCard.addView(fOU, inputLp());
        nameCard.addView(label("O 组织"));
        fO = input("MaCang", "MaCang"); nameCard.addView(fO, inputLp());
        nameCard.addView(label("L 城市"));
        fL = input("Chongqing", "Chongqing"); nameCard.addView(fL, inputLp());
        nameCard.addView(label("ST 省份"));
        fST = input("Chongqing", "Chongqing"); nameCard.addView(fST, inputLp());
        nameCard.addView(label("C 国家（两位）"));
        fC = input("CN", "CN"); nameCard.addView(fC, inputLp());
        p.addView(nameCard, cardLp());

        LinearLayout pwCard = card();
        pwCard.addView(sectionTitle("密钥库口令"));
        fPw = input("至少 6 位", X509Gen.randomPassword(24));
        fPw.setTypeface(Typeface.MONOSPACE);
        pwCard.addView(fPw, inputLp());
        TextView gen = linkBtn("🎲 重新随机生成一个强口令", new View.OnClickListener() {
            @Override public void onClick(View v) {
                fPw.setText(X509Gen.randomPassword(24));
            }
        });
        pwCard.addView(gen);
        TextView tip = tv("这个口令会和密钥一起保存，之后可随时在「我的密钥」里查看。", 11, C_MUTED);
        tip.setPadding(0, dp(8), 0, 0);
        tip.setLineSpacing(dp(3), 1f);
        pwCard.addView(tip);
        p.addView(pwCard, cardLp());

        TextView go = pill("⚡ 生成密钥", true, new View.OnClickListener() {
            @Override public void onClick(View v) { doGenerate(); }
        });
        p.addView(go, blockLp());

        return p;
    }

    void refreshChips() {
        // 重新渲染整页（保留已填值较麻烦，这里直接刷新 chip 状态）
        if (fAlias == null) return;
        // bits
        LinearLayout parent = (LinearLayout) bitsChip.getParent();
        for (int i = 0; i < parent.getChildCount(); i++) {
            View c = parent.getChildAt(i);
            if (c instanceof TextView && ((TextView) c).getText().toString().matches("\\d{4}")) {
                TextView t = (TextView) c;
                boolean on = t.getText().toString().equals(String.valueOf(selBits));
                styleChip(t, on);
            }
        }
        LinearLayout ap = (LinearLayout) sha256Chip.getParent();
        styleChip((TextView) ap.getChildAt(0), selAlg.equals(X509Gen.ALG_SHA256_RSA));
        styleChip((TextView) ap.getChildAt(2), selAlg.equals(X509Gen.ALG_SHA384_RSA));
    }

    /** 覆盖当前密钥前，先把旧的归档进保险箱，避免「以前那把」凭空消失 */
    void archiveCurrentKey() {
        if (!vault.hasKeystore()) return;
        try {
            byte[] old = vault.readKeystore();
            String pw = vault.password();
            String alias = vault.alias();
            String sha = vault.meta("sha256", "");
            String dn = vault.meta("dn", "");
            if (sha.length() == 0) {
                X509Gen.Result r = X509Gen.inspect(old, pw, alias);
                sha = r.fingerprintSha256();
                dn = r.dn;
                alias = r.alias;
            }
            vault.addKeystoreEntry(old, pw, alias, sha, dn);
        } catch (Throwable ignored) {
        }
    }

    void restoreKeyFromVault(final String name) {
        shell("设为当前密钥？", "当前这把会先自动归档进保险箱，不会丢。", null,
                "换成它", 0, new Act() {
                    @Override public void run() { doRestore(name); }
                }, "取消").show();
    }

    void doRestore(final String name) {
        final Dialog busy = busyDialog("正在切换密钥…");
        busy.show();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String[] kp = vault.readKeystoreEntry(name);
                    if (kp == null) throw new IllegalStateException("保险箱里找不到这条条目");
                    byte[] p12 = Base64.decode(kp[0], Base64.NO_WRAP);
                    String pw = kp[1];
                    X509Gen.Result r = X509Gen.inspect(p12, pw, null);
                    r.pkcs12 = p12;
                    r.password = pw;
                    archiveCurrentKey();
                    vault.writeKeystore(p12);
                    vault.saveMeta(r);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            toast("✅ 已切换为：" + name);
                            signKeySource = null;
                            render(PAGE_KEY);
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            errDialog("切换失败", String.valueOf(t.getMessage()));
                        }
                    });
                }
            }
        }).start();
    }

    void doGenerate() {
        String alias = fAlias.getText().toString().trim();
        if (alias.length() == 0) { toast("别名不能为空"); return; }
        String pw = fPw.getText().toString();
        if (pw.length() < 6) { toast("口令至少 6 位"); return; }
        int years;
        try { years = Integer.parseInt(fYears.getText().toString().trim()); }
        catch (Throwable t) { years = 25; }
        if (years < 1) years = 1;
        if (years > 60) years = 60;

        final X509Gen.Spec s = new X509Gen.Spec();
        s.alias = alias;
        s.password = pw;
        s.bits = selBits;
        s.sigAlg = selAlg;
        s.years = years;
        s.cn = fCN.getText().toString().trim();
        s.ou = fOU.getText().toString().trim();
        s.o  = fO.getText().toString().trim();
        s.l  = fL.getText().toString().trim();
        s.st = fST.getText().toString().trim();
        s.c  = fC.getText().toString().trim();
        if (s.c.length() != 2) { toast("国家代码需两位，如 CN"); return; }

        final Dialog busy = busyDialog("正在生成 " + selBits + " 位 RSA 密钥…\n\n位数越大越慢，请稍候");
        busy.show();

        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    X509Gen.Result r = X509Gen.generate(s);
                    boolean ok = X509Gen.verifyPkcs12(r.pkcs12, s.password, s.alias);
                    if (!ok) throw new IllegalStateException("生成后的密钥库回读自检失败");
                    archiveCurrentKey();
                    vault.writeKeystore(r.pkcs12);
                    vault.saveMeta(r);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            toast("✅ 密钥已生成并保存");
                            render(PAGE_KEY);
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            errDialog("生成失败", String.valueOf(t.getMessage()));
                        }
                    });
                }
            }
        }).start();
    }

    // ============================================================
    // 已发布的包：锁在「别名 → 私钥详情」子界面里
    // 记录格式：keySha|name|size|apkSha|time|url   （一行一条）
    // ============================================================

    List<String> releaseRecords(String keySha) {
        List<String> out = new java.util.ArrayList<String>();
        if (keySha == null || keySha.length() == 0) return out;
        String all = vault.meta("releases", "");
        if (all.length() == 0) return out;
        for (String line : all.split("\n")) {
            if (line.length() == 0) continue;
            String[] f = line.split("\\|", 6);
            if (f.length < 4) continue;
            if (!f[0].equalsIgnoreCase(keySha)) continue;
            out.add(line);
        }
        return out;
    }

    /** v2.2.3：删掉一条已发布包记录（登记错了能自己撤） */
    boolean removeReleaseRecord(String keySha, String name) {
        String all = vault.meta("releases", "");
        if (all == null || all.length() == 0) return false;
        List<String> keep = new java.util.ArrayList<String>();
        boolean hit = false;
        for (String l : all.split("\n")) {
            if (l.length() == 0) continue;
            String[] f = l.split("\\|", 6);
            if (f.length >= 2 && f[0].equalsIgnoreCase(keySha) && f[1].equals(name)) { hit = true; continue; }
            keep.add(l);
        }
        if (!hit) return false;
        StringBuilder sb = new StringBuilder();
        for (String l : keep) { if (sb.length() > 0) sb.append("\n"); sb.append(l); }
        vault.putMeta("releases", sb.toString());
        return true;
    }

    void addReleaseRecord(String keySha, String name, long size, String apkSha, String url) {
        if (keySha == null || keySha.length() == 0) return;
        String line = keySha + "|" + name + "|" + size + "|" + apkSha + "|"
                + System.currentTimeMillis() + "|" + (url == null ? "" : url);
        String all = vault.meta("releases", "");
        List<String> keep = new java.util.ArrayList<String>();
        for (String l : all.split("\n")) {
            if (l.length() == 0) continue;
            String[] f = l.split("\\|", 6);
            if (f.length >= 2 && f[0].equalsIgnoreCase(keySha) && f[1].equals(name)) continue; // 同名覆盖
            keep.add(l);
        }
        keep.add(line);
        while (keep.size() > 200) keep.remove(0); // v3.8.14：只留最近 200 条
        StringBuilder sb = new StringBuilder();
        for (String l : keep) { if (sb.length() > 0) sb.append("\n"); sb.append(l); }
        vault.putMeta("releases", sb.toString());
    }

    /** 出厂内置：本机密钥已对外发布过的官方包，首次进入自动登记，锁在私钥详情里 */
    void seedKnownReleases(String keySha) {
        if (keySha == null || keySha.length() == 0) return;
        String flat = keySha.replace(":", "").replace(" ", "").toUpperCase(Locale.US);
        if (!flat.equals("BC5DBB76C61D507E3B1B325D814460E7731218C7BE4050FF3BFEC74F38FFE7F7")) return;
        String[][] known = new String[][]{
                {"macang-v6.1.0.apk", "427129",
                        "a82c27c7eaac31dc83bbdfb1e16b95986ded1a11698813f9fd9c7d81517d1efe",
                        "https://aka.doubaocdn.com/s/UaFVE62K7b"},
                {"macang-v6.2.0.apk", "427129",
                        "1ad3493c951e815863229a2d113ba5177d70e417070c39f651a1d2c8e86e00c2",
                        "https://aka.doubaocdn.com/s/OoxXwUNsNs"}};
        for (String[] v : known) {
            if (releaseRecordExists(keySha, v[0])) continue;
            addReleaseRecord(keySha, v[0], 427129, v[2], v[3]);
        }
    }

    /**
     * v3.4.0：粘贴批量登记。
     * 钥匙箱没有网络权限，所以由码仓发布页「复制清单」生成纯文本，这里只做解析入库：
     * 每行一条，字段用 | 分隔：名称 | 字节数 | SHA-256 | 下载地址（后三项可留空）。
     */
    void importReleasesPaste(final String keySha) {
        final EditText in = new EditText(this);
        in.setHint("macang-v6.8.0.apk | 431225 | e5881a2b… | https://aka.doubaocdn.com/s/…");
        in.setHintTextColor(C_MUTED);
        in.setTextColor(C_TEXT);
        in.setTextSize(13);
        in.setTypeface(Typeface.MONOSPACE);
        in.setMinLines(6);
        in.setGravity(Gravity.TOP | Gravity.START);
        in.setPadding(dp(12), dp(10), dp(12), dp(10));
        in.setBackground(bg(0xFF0B0F14, dp(10), C_BORDER, 1));
        // v3.6.1：弹窗一打开就把系统剪贴板里的清单填进来（以前只给 hint，用户得长按手动粘贴，
        // 手机上这一步特别费劲）。剪贴板为空才留空让用户自己贴。
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                    && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                String clip = cs == null ? "" : cs.toString().trim();
                if (clip.length() > 0) {
                    in.setText(clip);
                    in.setSelection(clip.length());
                }
            }
        } catch (Throwable ignored) { }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView tip = tv("一行一个包：名称 | 字节数 | SHA-256 | 下载地址。只收 .apk（zip、说明会自动忽略），后三项可留空。", 11, C_MUTED);
        tip.setPadding(dp(4), 0, dp(4), dp(10));
        tip.setLineSpacing(dp(3), 1f);
        box.addView(tip);
        box.addView(in, new LinearLayout.LayoutParams(MATCH, WRAP));

        new AlertDialog.Builder(this).setTitle("粘贴清单").setView(box)
                .setPositiveButton("登记", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int n = parseReleaseLines(keySha, String.valueOf(in.getText()));
                        if (n <= 0) { toast("没读到 .apk 条目，检查一下格式"); return; }
                        detailCache.clear();
                        toast("已登记 " + n + " 个包");
                        render(PAGE_DETAIL);
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    /**
     * v3.6.0：缺指纹的老记录（老版本 Release 没挂 .sha256，清单里那一段就是空的）。
     * 返回第一条缺指纹的包名，没有就 null。
     */
    String firstMissingSha(String keySha) {
        for (String line : releaseRecords(keySha)) {
            String[] f = line.split("\\|", 6);
            if (f.length < 4) continue;
            if (f[3].length() != 64) return f[1];
        }
        return null;
    }

    /** 选一次同一份 APK，读指纹写回原有那条（同名覆盖），不新增记录 */
    void fixMissingSha(String keySha, String name) {
        fixReleaseName = name;
        regKeySha = keySha;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, REQ_REG_APK); }
        catch (Throwable t) { errDialog("无法打开文件选择器", String.valueOf(t.getMessage())); }
    }

    /**
     * v3.6.0：核对「本机装着的码仓」是不是这把钥匙签出来的。
     * 读已安装包的 versionName + 它自己的 base.apk，现算 SHA-256，和已登记记录比对。
     */
    void checkInstalledApk(final String keySha) {
        final Dialog busy = busyDialog("正在读取本机已安装的码仓…");
        busy.show();
        new Thread(new Runnable() {
            @Override public void run() {
                String pkg = "com.macang.app";
                String ver = "";
                String path = null;
                String sha = "";
                String err = null;
                try {
                    android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(pkg, 0);
                    ver = pi.versionName == null ? "" : pi.versionName;
                    path = pi.applicationInfo == null ? null : pi.applicationInfo.publicSourceDir;
                    if (path == null) throw new Throwable("系统没给出安装包路径");
                    java.io.File f = new java.io.File(path);
                    if (!f.canRead()) throw new Throwable("安装包不可读（系统限制）");
                    java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                    java.io.FileInputStream fis = new java.io.FileInputStream(f);
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = fis.read(buf)) > 0) md.update(buf, 0, n);
                    fis.close();
                    byte[] d = md.digest();
                    StringBuilder hx = new StringBuilder();
                    for (byte b : d) hx.append(String.format("%02x", b));
                    sha = hx.toString();
                } catch (Throwable t) {
                    err = t.getClass().getSimpleName().equals("NameNotFoundException")
                            ? "本机没装码仓" : String.valueOf(t.getMessage());
                }
                final String fVer = ver, fSha = sha, fPath = path, fErr = err;
                ui.post(new Runnable() {
                    @Override public void run() {
                        busy.dismiss();
                        showInstalledResult(keySha, fVer, fSha, fPath, fErr);
                    }
                });
            }
        }).start();
    }

    void showInstalledResult(String keySha, String ver, String sha, String path, String err) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        if (err != null) {
            box.addView(kvLine("结果", err, C_TEXT, 13));
            shell("核对本机已装的码仓", null, box, "关闭", 0, null, null);
            return;
        }
        // 找记录：文件名里带这个版本号的第一条
        String hitName = null, hitSha = "";
        for (String line : releaseRecords(keySha)) {
            String[] f = line.split("\\|", 6);
            if (f.length < 4) continue;
            if (ver.length() > 0 && f[1].contains(ver)) { hitName = f[1]; hitSha = f[3]; break; }
        }
        box.addView(kvLine("本机装着", "macang v" + ver, C_TEXT, 13));
        box.addView(kvLine("安装包", path == null ? "-" : path, C_MUTED, 10));
        LinearLayout h1 = new LinearLayout(this);
        h1.setOrientation(LinearLayout.VERTICAL);
        h1.setPadding(0, dp(10), 0, 0);
        h1.addView(tv("本机现算的 SHA-256", 11, C_MUTED));
        TextView a = monoText(sha); a.setTextSize(10); h1.addView(a);
        box.addView(h1);

        String verdict;
        int color;
        if (hitName == null) {
            verdict = "钥匙箱里没有 v" + ver + " 这条记录 —— 到「粘贴清单批量登记」把这一版登记进来再核。";
            color = C_MUTED;
        } else if (hitSha.length() != 64) {
            verdict = "找到记录「" + hitName + "」，但它没有指纹，没法比。用上面的「补指纹」选一份同一版 APK 存进去。";
            color = C_MUTED;
        } else if (hitSha.equalsIgnoreCase(sha)) {
            verdict = "指纹一致 —— 本机这个包就是记录里的「" + hitName + "」，没被换过。";
            color = 0xFF35C759;
        } else {
            verdict = "指纹不一致 —— 本机这个包不是记录里「" + hitName + "」该是的那一份，别当官方包用。";
            color = 0xFFFF3B30;
        }
        if (hitName != null) {
            box.addView(kvLine("记录里的包", hitName, C_TEXT, 12));
            LinearLayout h2 = new LinearLayout(this);
            h2.setOrientation(LinearLayout.VERTICAL);
            h2.setPadding(0, dp(6), 0, 0);
            h2.addView(tv("记录里的 SHA-256", 11, C_MUTED));
            TextView b2 = monoText(hitSha.length() == 64 ? hitSha : "（空）"); b2.setTextSize(10); h2.addView(b2);
            box.addView(h2);
        }
        TextView vv = tv(verdict, 12, color);
        vv.setLineSpacing(dp(4), 1f);
        vv.setPadding(0, dp(12), 0, 0);
        box.addView(vv);
        shell("核对本机已装的码仓", null, box, "关闭", 0, null, null);
    }

    /** 逐行解析并入库，返回成功条数；同名覆盖靠 addReleaseRecord 保证 */
    int parseReleaseLines(String keySha, String text) {
        if (text == null) return 0;
        int n = 0;
        for (String raw : text.split("\r?\n")) {
            String line = raw.trim();
            if (line.length() == 0 || line.startsWith("#")) continue;
            String[] f = line.split("\\s*[|,，]\\s*", -1);
            String name = f.length > 0 ? f[0].trim() : "";
            if (name.length() == 0) continue;
            name = name.substring(name.lastIndexOf('/') + 1);
            if (!name.toLowerCase(Locale.US).endsWith(".apk")) continue;
            long size = 0;
            if (f.length > 1) { try { size = Long.parseLong(f[1].trim()); } catch (Throwable ignored) { } }
            String apkSha = f.length > 2 ? cleanSha(f[2]) : "";
            String url = f.length > 3 ? f[3].trim() : "";
            addReleaseRecord(keySha, name, size, apkSha, url);
            n++;
        }
        return n;
    }

    /**
     * v3.5.0：按名字里的版本号逐段比大小（macang-v6.9.0.apk / macang-v5.40.11.apk / 纯 6.9.0 都吃）。
     * 没有数字段的按字符串比。返回 -1/0/1。
     */
    int cmpVer(String a, String b) {
        int[] va = verParts(a), vb = verParts(b);
        if (va == null || vb == null) return String.valueOf(a).compareToIgnoreCase(String.valueOf(b)) == 0
                ? 0 : (String.valueOf(a).compareToIgnoreCase(String.valueOf(b)) < 0 ? -1 : 1);
        int len = Math.max(va.length, vb.length);
        for (int i = 0; i < len; i++) {
            int x = i < va.length ? va[i] : 0;
            int y = i < vb.length ? vb[i] : 0;
            if (x != y) return x < y ? -1 : 1;
        }
        return 0;
    }

    private int[] verParts(String s) {
        if (s == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d+(?:\\.\\d+){1,4})").matcher(s);
        if (!m.find()) return null;
        String[] ps = m.group(1).split("\\.");
        int[] out = new int[ps.length];
        for (int i = 0; i < ps.length; i++) {
            try { out[i] = Integer.parseInt(ps[i]); } catch (Throwable t) { out[i] = 0; }
        }
        return out;
    }

    String cleanSha(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase(Locale.US).replace(" ", "");
        if (t.startsWith("sha256:")) t = t.substring(7);
        if (t.length() == 64) return t;
        return "";
    }

    /** v2.2.2：手动把某个官方包登记到这把私钥下（名称必填，其余可留空） */
    /** v3.0.0：不再让人手打四个框——选一个 APK，文件名/大小/SHA-256 自动读出来 */
    void startRegisterRelease(String keySha) {
        regKeySha = keySha;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, REQ_REG_APK); }
        catch (Throwable t) { errDialog("无法打开文件选择器", String.valueOf(t.getMessage())); }
    }

    void onRegApkPicked(final Uri uri) {
        final Dialog busy = busyDialog("正在读取安装包…");
        busy.show();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String nm = displayNameOf(uri);
                    if (nm == null || nm.length() == 0) nm = "package.apk";
                    File tmp = copyUriToCache(uri, "reg.apk");
                    long size = tmp.length();
                    java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                    java.io.FileInputStream fis = new java.io.FileInputStream(tmp);
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = fis.read(buf)) > 0) md.update(buf, 0, n);
                    fis.close();
                    tmp.delete();
                    byte[] d = md.digest();
                    StringBuilder hx = new StringBuilder();
                    for (byte b : d) hx.append(String.format("%02x", b));
                    final String fNm = nm, fHex = hx.toString();
                    final long fSize = size;
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            confirmRegisterRelease(regKeySha, fNm, fSize, fHex);
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        @Override public void run() { busy.dismiss(); errDialog("读取失败", String.valueOf(t.getMessage())); }
                    });
                }
            }
        }).start();
    }

    String displayNameOf(Uri uri) {
        try {
            android.database.Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                try {
                    int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (c.moveToFirst() && idx >= 0) return c.getString(idx);
                } finally { c.close(); }
            }
        } catch (Throwable ignored) { }
        String p = uri.getLastPathSegment();
        if (p == null) return null;
        int slash = p.lastIndexOf('/');
        if (slash >= 0) p = p.substring(slash + 1);
        // v3.8.0：SAF 常常只给 "document:84296"，以前直接当文件名，显示与保存都成了怪名字
        if (p.startsWith("document:")) p = p.substring("document:".length());
        if (p.startsWith("raw:")) p = p.substring("raw:".length());
        int colon = p.lastIndexOf(':');
        if (colon >= 0) p = p.substring(colon + 1);
        if (!p.toLowerCase(Locale.US).endsWith(".apk")) p = p + ".apk";
        return p;
    }

    /** 自动读到的三项摆出来给人过目，只需要决定要不要补一条下载地址 */
    void confirmRegisterRelease(final String keySha, final String name, final long size, final String apkSha) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(kvLine("包文件名", fixReleaseName != null ? fixReleaseName : name, C_TEXT, 13));
        if (fixReleaseName != null) {
            box.addView(kvLine("补指纹", "写回原有记录「" + fixReleaseName + "」，不新增条目", 0xFF35C759, 11));
        }
        box.addView(kvLine("大小", fmtSize(size), C_MUTED, 12));
        LinearLayout hb = new LinearLayout(this);
        hb.setOrientation(LinearLayout.VERTICAL);
        hb.setPadding(0, dp(10), 0, 0);
        hb.addView(tv("SHA-256（自动算出）", 11, C_MUTED));
        TextView hx = monoText(apkSha);
        hx.setTextSize(10);
        hb.addView(hx);
        box.addView(hb);

        box.addView(tv("下载地址（可留空）", 12, C_MUTED));
        final EditText uE = input("https://…（留空就只存包本身）", "");
        box.addView(uE);

        final String finalName = fixReleaseName != null ? fixReleaseName : name;
        shell(fixReleaseName != null ? "补指纹" : "登记已发布的包",
                "确认这是用这把钥匙签出来的官方包。", box, "保存", 0, new Act() {
            @Override public void run() {
                String u = uE.getText().toString().trim();
                addReleaseRecord(keySha, finalName, size, apkSha, u);
                fixReleaseName = null;
                toast("已登记：" + finalName);
                render(PAGE_DETAIL);
            }
        }, "取消").show();
    }

    /** 一行「标题 —— 值」，详情里到处用 */
    LinearLayout kvLine(String k, String v, int color, int vSize) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(8), 0, 0);
        r.addView(tv(k, 11, C_MUTED));
        TextView val = tv(v, vSize, color);
        val.setTextIsSelectable(true);
        val.setLineSpacing(dp(3), 1f);
        r.addView(val);
        return r;
    }

    String fmtSize(long b) {
        if (b <= 0) return "未记录";
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        return String.format(Locale.US, "%.2f MB", b / 1048576.0);
    }

    boolean releaseRecordExists(String keySha, String name) {
        for (String l : releaseRecords(keySha)) {
            String[] f = l.split("\\|", 6);
            if (f.length >= 2 && f[1].equals(name)) return true;
        }
        return false;
    }

    // ============================================================
    // 页 3：口令保险箱
    // ============================================================

    String kindLabel(String kind) {
        if ("pw".equals(kind)) return "口令";
        if ("url".equals(kind)) return "链接";
        if ("keystore".equals(kind)) return "密钥";
        return "文本";
    }

    /** 保险箱列表顺序：密钥类在前（点进去是私钥内容），再按口令、链接、文本 */
    List<Vault.Entry> sortVaultEntries(List<Vault.Entry> src) {
        List<Vault.Entry> out = new java.util.ArrayList<Vault.Entry>();
        String[] order = {"keystore", "pw", "url", "other"};
        for (String k : order) {
            for (Vault.Entry en : src) {
                String kk = en.kind == null ? "other" : en.kind;
                if (kk.equals(k)) out.add(en);
            }
        }
        for (Vault.Entry en : src) if (!out.contains(en)) out.add(en);
        return out;
    }

    View buildVaultPage() {
        LinearLayout p = pageBox();

        TextView d = tv("列表只显示别名；点别名进下一层看内容。🔑 条目点进去是这把私钥的全部信息（含已发布的包）。别名可用中文。", 11, C_MUTED);
        d.setPadding(dp(4), 0, dp(4), dp(2));
        d.setLineSpacing(dp(3), 1f);
        p.addView(d);

        List<Vault.Entry> list = sortVaultEntries(vault.entries());
        final List<Vault.Entry> allVaultEntries = new java.util.ArrayList<Vault.Entry>(list);
        // v3.8.22：保险箱条目多了以后按别名/类型搜一下，键盘回车即筛
        // v3.8.23：不再等到 5 条才出现——有条目就能搜，并给「全部 / 密钥 / 口令」快捷筛
        if (!list.isEmpty()) {
            LinearLayout sc = card();
            final EditText q = input("搜索别名或类型（如 测试、密钥）；留空=全部", vaultQ);
            q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            q.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                    vaultQ = v.getText().toString().trim();
                    render(PAGE_VAULT);
                    return true;
                }
            });
            sc.addView(q);
            LinearLayout sb = new LinearLayout(this);
            sb.setOrientation(LinearLayout.HORIZONTAL);
            sb.setPadding(0, dp(8), 0, 0);
            TextView go = pill("搜索", false, new View.OnClickListener() {
                @Override public void onClick(View v) { vaultQ = q.getText().toString().trim(); render(PAGE_VAULT); }
            });
            sb.addView(go, new LinearLayout.LayoutParams(0, dp(40), 1f));
            sb.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
            TextView cl = pill("清除", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    vaultQ = "";
                    q.setText("");
                    render(PAGE_VAULT);
                }
            });
            sb.addView(cl, new LinearLayout.LayoutParams(0, dp(40), 1f));
            sc.addView(sb);
            // v3.8.23：类型快捷筛——密钥 / 口令 / 其他，一点就只看这一类
            LinearLayout kb = new LinearLayout(this);
            kb.setOrientation(LinearLayout.HORIZONTAL);
            kb.setPadding(0, dp(8), 0, 0);
            final String[] kNames = {"全部", "🔑 密钥", "🔒 口令"};
            for (int ki = 0; ki < 3; ki++) {
                final int kIdx = ki;
                TextView kp = pill(kNames[ki], vaultKindFilter == ki, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        vaultKindFilter = kIdx;
                        render(PAGE_VAULT);
                    }
                });
                kp.setTextSize(11);
                kb.addView(kp, new LinearLayout.LayoutParams(0, dp(38), 1f));
                if (ki < 2) kb.addView(new View(this), new LinearLayout.LayoutParams(dp(6), dp(38)));
            }
            sc.addView(kb);
            p.addView(sc, cardLp());
            String qq = vaultQ == null ? "" : vaultQ.trim().toLowerCase(Locale.US);
            List<Vault.Entry> hits = new java.util.ArrayList<Vault.Entry>();
            for (Vault.Entry en : allVaultEntries) {
                boolean isKs0 = "keystore".equals(en.kind);
                if (vaultKindFilter == 1 && !isKs0) continue;
                if (vaultKindFilter == 2 && isKs0) continue;
                if (qq.length() > 0) {
                    String hay = (en.name == null ? "" : en.name.toLowerCase(Locale.US)) + " "
                            + (en.kind == null ? "" : en.kind.toLowerCase(Locale.US)) + " "
                            + kindLabel(en.kind).toLowerCase(Locale.US);
                    if (!hay.contains(qq)) continue;
                }
                hits.add(en);
            }
            list = hits;
        }
        if (list.isEmpty() && allVaultEntries.size() > 0) {
            LinearLayout e = card();
            TextView t = tv((vaultQ != null && vaultQ.trim().length() > 0
                    ? "没有匹配「" + vaultQ + "」的条目。"
                    : "这一类里还没有条目。") + "换个词或点上面「清除 / 全部」。", 12, C_MUTED);
            t.setGravity(Gravity.CENTER);
            e.addView(t);
            p.addView(e, cardLp());
            p.addView(groupTitle("共 " + allVaultEntries.size() + " 条 · 命中 0"));
        } else if (!list.isEmpty()) {
            boolean vFiltered = (vaultQ != null && vaultQ.trim().length() > 0) || vaultKindFilter != 0;
            p.addView(groupTitle(vFiltered
                    ? "共 " + allVaultEntries.size() + " 条 · 命中 " + list.size()
                    : "共 " + list.size() + " 条"));
        }
        if (list.isEmpty() && allVaultEntries.size() == 0) {
            LinearLayout e = card();
            TextView t = tv("还没有条目", 13, C_MUTED);
            t.setGravity(Gravity.CENTER);
            e.addView(t);
            p.addView(e, cardLp());
        } else if (!list.isEmpty()) {
            for (final Vault.Entry en : list) {
                LinearLayout.LayoutParams lp = cardLp();
                lp.topMargin = dp(6);
                final boolean isKs = "keystore".equals(en.kind);
                String badge = kindLabel(en.kind);
                boolean hl = false;
                if (isKs) {
                    String[] kp = en.value.split("\\|", 5);
                    String kf = kp.length > 3 ? kp[3] : "";
                    hl = kf.length() > 0 && kf.equalsIgnoreCase(vault.meta("sha256", ""));
                    badge = hl ? "🔑 当前密钥" : "🔑 密钥";
                }
                final String enName = en.name;
                View.OnClickListener quick = isKs ? new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        // v3.8.26：不进详情页，直接拿这把去签
                        signKeySource = enName;
                        signOutBytes = null; signOutFp = null; signOutInfo = null; signPrecheck = null;
                        exportTarget = null;
                        render(PAGE_SIGN);
                    }
                } : null;
                p.addView(keyRow(en.name, badge, hl, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (isKs) {
                            detailTarget = en.name;
                            detailFrom = PAGE_VAULT;
                            render(PAGE_DETAIL);
                        } else {
                            entryTarget = en.name;
                            detailFrom = PAGE_VAULT;
                            render(PAGE_ENTRY);
                        }
                    }
                }, quick, "✍ 签"), lp);
            }
        }

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.VERTICAL);
        acts.setPadding(0, dp(18), 0, 0);
        acts.addView(pill("＋ 添加条目", true, new View.OnClickListener() {
            @Override public void onClick(View v) { addEntryDialog(); }
        }), blockLp());
        acts.addView(spacer(10));
        acts.addView(pill("🔑 存入当前密钥", false, new View.OnClickListener() {
            @Override public void onClick(View v) { saveCurrentKeyToVault(); }
        }), blockLp());
        p.addView(acts);
        p.addView(footNote("别名可用中文；只有证书内部的 alias 建议保持英文（keytool 与 CI 命令行对中文别名容易乱码）。\n全部条目用 Android Keystore 的 AES-256-GCM 加密，卸载即失效。"));

        return p;
    }

    /** 页面底部的灰色说明脚注：所有页面同一处、同一字号 */
    TextView footNote(String text) {
        TextView t = tv(text, 11, C_MUTED);
        t.setPadding(dp(4), dp(14), dp(4), 0);
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    // ============================================================
    // 子页：单条保险箱条目
    // ============================================================

    View buildEntryDetailPage() {
        LinearLayout p = pageBox();

        TextView back = linkBtn("‹ 返回保险箱", new View.OnClickListener() {
            @Override public void onClick(View v) { render(PAGE_VAULT); }
        });
        back.setPadding(dp(2), 0, 0, dp(6));
        p.addView(back);

        Vault.Entry target = null;
        for (Vault.Entry e : vault.entries()) {
            if (e.name.equals(entryTarget)) { target = e; break; }
        }
        if (target == null) {
            LinearLayout c = card();
            c.addView(tv("这条条目已经不存在了。", 13, C_AMBER));
            p.addView(c, cardLp());
            return p;
        }
        final Vault.Entry entry = target;

        LinearLayout infoCard = card();
        infoCard.addView(sectionTitle("条目信息"));
        infoCard.addView(kv("别名", entry.name));
        infoCard.addView(kv("类型", kindLabel(entry.kind)));
        p.addView(infoCard, cardLp());

        LinearLayout valCard = card();
        valCard.addView(sectionTitle("内容"));
        final boolean masked = "pw".equals(entry.kind);
        final TextView val = tv(masked ? "••••••••••••" : entry.value,
                13, masked ? C_MUTED : C_GREEN_LT);
        applyMono(val, entry.value);
        val.setLineSpacing(dp(4), 1f);
        val.setTextIsSelectable(true);
        valCard.addView(val);
        if (masked) {
            valCard.addView(linkBtn("👁 显示 / 隐藏", new View.OnClickListener() {
                boolean shown = false;
                @Override public void onClick(View v) {
                    shown = !shown;
                    val.setText(shown ? entry.value : "••••••••••••");
                    val.setTextColor(shown ? C_GREEN_LT : C_MUTED);
                }
            }));
        }
        valCard.addView(linkBtn("📋 复制内容", new View.OnClickListener() {
            @Override public void onClick(View v) { copy(entry.value); toast("已复制"); }
        }));
        p.addView(valCard, cardLp());

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.VERTICAL);
        acts.setPadding(0, dp(16), 0, 0);
        acts.addView(pill("✏️ 重命名", true, new View.OnClickListener() {
            @Override public void onClick(View v) { renameEntryDialog(entry.name); }
        }), blockLp());
        acts.addView(spacer(10));
        acts.addView(pillDanger("🗑 删除这条", new View.OnClickListener() {
            @Override public void onClick(View v) { confirmDelete(entry.name); }
        }), blockLp());
        p.addView(acts);
        p.addView(footNote("本条用 Android Keystore 的 AES-256-GCM 加密，卸载即失效。"));

        return p;
    }

    /** 点一行 → 完整详情：大小、时间、APK 指纹、下载地址，全部可直接复制/打开 */
    void showReleaseDialog(final String keySha, final String name, final String size, final String apkSha,
                           final String time, final String url) {
        long sz = 0, ms = 0;
        try { sz = Long.parseLong(size.length() > 0 ? size : "0"); } catch (Throwable ignored) { }
        try { ms = Long.parseLong(time.length() > 0 ? time : "0"); } catch (Throwable ignored) { }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = tv(name, 15, C_TEXT);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        t1.setTextIsSelectable(true);
        box.addView(t1);
        TextView sub = tv(fmtSize(sz) + " · 登记于 " + fmtDate(ms), 11, C_MUTED);
        sub.setPadding(0, dp(4), 0, 0);
        box.addView(sub);

        LinearLayout hb = new LinearLayout(this);
        hb.setOrientation(LinearLayout.VERTICAL);
        hb.setPadding(0, dp(12), 0, 0);
        hb.addView(tv("APK 的 SHA-256", 11, C_MUTED));
        TextView hx = monoText(apkSha.length() > 0 ? apkSha : "（未记录）");
        hx.setTextSize(10);
        hb.addView(hx);
        box.addView(hb);

        if (url != null && url.length() > 0) {
            LinearLayout ub = new LinearLayout(this);
            ub.setOrientation(LinearLayout.VERTICAL);
            ub.setPadding(0, dp(12), 0, 0);
            ub.addView(tv("下载地址", 11, C_MUTED));
            TextView u = tv(url, 11, C_GREEN_LT);
            u.setTextIsSelectable(true);
            u.setLineSpacing(dp(3), 1f);
            ub.addView(u);
            box.addView(ub);
        } else {
            box.addView(tv("这个包还没记下载地址，点「＋ 登记已发布的包」重新选一次同一份包就能补上。",
                    11, C_MUTED));
        }

        TextView c1 = linkBtn("📋 复制 APK 指纹", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (apkSha.length() == 0) { toast("这条没有指纹"); return; }
                copy(apkSha); toast("APK 指纹已复制");
            }
        });
        box.addView(c1);
        if (url != null && url.length() > 0) {
            box.addView(linkBtn("📋 复制下载地址", new View.OnClickListener() {
                @Override public void onClick(View v) { copy(url); toast("下载地址已复制"); }
            }));
            box.addView(linkBtn("🌐 打开下载页", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } catch (Throwable t) {
                        toast("这台机器没有能打开网页的应用，地址可复制出来");
                    }
                }
            }));
        }
        final Dialog[] dref = new Dialog[1];
        box.addView(linkBtn("🗑 删除这条记录", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!removeReleaseRecord(keySha, name)) { toast("删除失败"); return; }
                if (dref[0] != null) dref[0].dismiss();   // v3.0.1：删完先把弹窗关掉，否则会停在旧记录上
                toast("已删除：" + name);
                render(PAGE_DETAIL);
            }
        }));
        dref[0] = shell("已发布的包", null, box, "关闭", 0, null, null);
        dref[0].show();
    }

    void renameEntryDialog(final String oldName) {
        final EditText e = input("新名称（支持中文）", oldName);
        shell("重命名", null, e, "保存", 0, new Act() {
            @Override public void run() {
                String nn = e.getText().toString().trim();
                if (nn.length() == 0) { toast("名称不能为空"); return; }
                if (!vault.renameEntry(oldName, nn)) { toast("这个名称已经有了"); return; }
                entryTarget = nn;
                toast("已重命名");
                render(PAGE_ENTRY);
            }
        }, "取消").show();
    }

    void saveCurrentKeyToVault() {
        if (!vault.hasKeystore()) {
            errDialog("本机没有密钥", "先到「生成新密钥」生成一把，或在「导出与备份」里导入。");
            return;
        }
        final Dialog busy = busyDialog("正在存入保险箱…");
        busy.show();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    byte[] p12 = vault.readKeystore();
                    String pw = vault.password();
                    X509Gen.Result r = X509Gen.inspect(p12, pw, vault.alias());
                    final String name = vault.addKeystoreEntry(p12, pw, r.alias,
                            r.fingerprintSha256(), r.dn);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            toast("✅ 已存入：" + name);
                            render(current == PAGE_VAULT ? PAGE_VAULT : PAGE_KEY);
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            errDialog("存入失败", String.valueOf(t.getMessage()));
                        }
                    });
                }
            }
        }).start();
    }

    void addEntryDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, 0);

        final EditText n = input("名称（支持中文），如：仓库口令", "");
        final EditText v = input("内容", "");
        box.addView(n, inputLp());
        box.addView(v, inputLp());

        final boolean[] asPw = {true};
        final TextView[] toggleHolder = new TextView[1];
        toggleHolder[0] = linkBtn("类型：口令（遮蔽显示）", new View.OnClickListener() {
            @Override public void onClick(View view) {
                asPw[0] = !asPw[0];
                toggleHolder[0].setText("类型：" + (asPw[0] ? "口令（遮蔽显示）" : "普通文本"));
            }
        });
        box.addView(toggleHolder[0]);

        shell("添加条目", null, box, "保存", 0, new Act() {
            @Override public void run() {
                String name = n.getText().toString().trim();
                String val = v.getText().toString();
                if (name.length() == 0) { toast("名称不能为空"); return; }
                vault.addEntry(name, val, asPw[0] ? "pw" : "note");
                render(PAGE_VAULT);
            }
        }, "取消").show();
    }

    void confirmDelete(final String name) {
        shell("删除这一条？", "「" + name + "」删除后无法恢复。", null,
                "删除", 2, new Act() {
                    @Override public void run() {
                        vault.removeEntry(name);
                        toast("已删除");
                        render(PAGE_VAULT);
                    }
                }, "取消").show();
    }

    // ============================================================
    // 页 4：校验 APK 签名
    // ============================================================

    View buildVerifyPage() {
        LinearLayout p = pageBox();

        LinearLayout head = card();
        head.addView(sectionTitle("比对 APK 与当前密钥"));
        TextView d = tv("选一个 APK，读出它的签名证书 SHA-256，和「我的密钥」里的指纹比对。"
                + "一致说明是同一把钥匙签的，可以覆盖升级。", 12, C_MUTED);
        d.setLineSpacing(dp(4), 1f);
        head.addView(d);
        p.addView(head, cardLp());

        TextView pick = pill("📦 选择 APK 文件", true, new View.OnClickListener() {
            @Override public void onClick(View v) { startPickApk(); }
        });
        p.addView(pick, blockLp());

        // 对比基准：把要比对的那把钥匙摆出来，页面不空、也少一次跳转
        String baseAlias = vault.meta("alias", "");
        String baseSha = vault.meta("sha256", "");
        int baseBits = 0;
        try { baseBits = Integer.parseInt(vault.meta("bits", "0")); } catch (Exception ignored) {}
        LinearLayout base = card();
        base.addView(sectionTitle("对比基准 · 当前密钥"));
        if (baseAlias.length() == 0) {
            TextView none = tv("本机还没有密钥，先到「生成新密钥」建一把。", 12, C_MUTED);
            none.setLineSpacing(dp(4), 1f);
            base.addView(none);
        } else {
            LinearLayout brow = new LinearLayout(this);
            brow.setOrientation(LinearLayout.HORIZONTAL);
            brow.setGravity(Gravity.CENTER_VERTICAL);
            TextView bn = tv(baseAlias, 16, C_TEXT);
            bn.setTypeface(Typeface.DEFAULT_BOLD);
            bn.setSingleLine(true);
            bn.setEllipsize(android.text.TextUtils.TruncateAt.END);
            brow.addView(bn, new LinearLayout.LayoutParams(0, WRAP, 1f));
            if (baseBits > 0) {
                TextView bb = tv(baseBits + " 位", 10, C_GREEN_LT);
                bb.setPadding(dp(8), dp(3), dp(8), dp(3));
                bb.setBackground(bg(0x1F3FB950, dp(9), C_GREEN_LT, 1));
                brow.addView(bb, new LinearLayout.LayoutParams(WRAP, WRAP));
            }
            base.addView(brow);
            if (baseSha.length() > 0) {
                TextView bs = monoText(baseSha);
                bs.setPadding(0, dp(10), 0, 0);
                base.addView(bs);
            }
            base.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { render(PAGE_KEY); }
            });
            base.setClickable(true);
        }
        p.addView(base, cardLp());

        if (verifyResult != null) {
            LinearLayout c = card();
            c.addView(sectionTitle("签名证书 SHA-256"));
            c.addView(monoText(verifyResult));

            String mine = vault.meta("sha256", "");
            boolean match = mine.length() > 0 && mine.equalsIgnoreCase(verifyResult);
            TextView st = tv(match ? "✅ 与当前密钥一致，可以覆盖升级"
                            : (mine.length() == 0 ? "ℹ️ 本机还没有密钥，无法比对" : "⚠️ 与当前密钥不一致，装前需卸载旧版"),
                   13, match ? C_GREEN_LT : C_AMBER);
            st.setPadding(0, dp(12), 0, 0);
            st.setLineSpacing(dp(3), 1f);
            c.addView(st);

            if (verifyScheme != null) {
                TextView sc = tv("签名方案：" + verifyScheme, 12, C_MUTED);
                sc.setPadding(0, dp(8), 0, 0);
                c.addView(sc);
            }
            p.addView(c, cardLp());
        }

        return p;
    }

    void startPickApk() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, REQ_APK); }
        catch (Throwable t) { errDialog("无法打开文件选择器", String.valueOf(t.getMessage())); }
    }

    void onApkPicked(Uri uri) {
        final Dialog busy = busyDialog("正在解析签名…");
        busy.show();
        try {
            File tmp = copyUriToCache(uri, "pick.apk");
            final String scheme = ApkSign.schemes(tmp);
            List<String> fps = ApkSign.fingerprints(tmp);
            busy.dismiss();
            if (fps.isEmpty()) {
                verifyResult = null;
                errDialog("读不到签名", "这个 APK 没有 v1/v2/v3 签名，或格式异常。");
                return;
            }
            verifyResult = fps.get(0);
            verifyScheme = scheme;
            render(PAGE_VERIFY);
        } catch (final Throwable t) {
            busy.dismiss();
            errDialog("解析失败", String.valueOf(t.getMessage()));
        }
    }

    // ============================================================
    // 页 5：签名 APK
    // ============================================================

    View buildSignPage() {
        LinearLayout p = pageBox();

        TextView tip = tv("私钥只在签名那一刻解密一次，签完释放；全程不联网。", 11, C_MUTED);
        tip.setPadding(dp(4), 0, dp(4), dp(4));
        p.addView(tip);

        // ---- 一行说清用哪把私钥 ----
        LinearLayout keyCard = card();
        keyCard.addView(sectionTitle("将使用的私钥"));
        String kTitle, kBadge, kFp;
        if (signKeySource == null) {
            kTitle = vault.hasKeystore() ? vault.alias() : "未设置";
            int kb = vault.metaInt("bits", 0);
            kBadge = kb > 0 ? kb + " 位" : "";
            kFp = vault.meta("sha256", "");
        } else {
            String[] kp = vault.readKeystoreEntry(signKeySource);
            kTitle = kp == null ? "条目已失效" : kp[2];
            kBadge = "保险箱";
            kFp = kp == null ? "" : kp[3];
        }

        LinearLayout krow = new LinearLayout(this);
        krow.setOrientation(LinearLayout.HORIZONTAL);
        krow.setGravity(Gravity.CENTER_VERTICAL);


        TextView kn = tv(kTitle, 15, C_TEXT);
        kn.setTypeface(Typeface.DEFAULT_BOLD);
        kn.setSingleLine(true);
        kn.setEllipsize(android.text.TextUtils.TruncateAt.END);
        krow.addView(kn, new LinearLayout.LayoutParams(0, WRAP, 1f));

        if (kBadge.length() > 0) {
            TextView kbg = tv(kBadge, 10, C_GREEN_LT);
            kbg.setPadding(dp(8), dp(3), dp(8), dp(3));
            kbg.setBackground(bg(0x1F3FB950, dp(9), C_GREEN_LT, 1));
            krow.addView(kbg);
        }
        keyCard.addView(krow);

        if (kFp.length() > 0) {
            TextView kf = tv(kFp.length() > 17 ? kFp.substring(0, 17) : kFp, 10, C_MUTED);
            kf.setTypeface(Typeface.MONOSPACE);
            kf.setPadding(0, dp(6), 0, 0);
            keyCard.addView(kf);
        }
        // v3.8.25：这把钥匙的历史战绩——签成几次、最近一次什么时候
        try {
            String aliasWant = kTitle;
            int okN = 0, failN = 0;
            long lastTs = 0;
            for (String lg : prefs().getString("signlog", "").split("\n")) {
                if (lg.trim().length() == 0) continue;
                String[] g = lg.split("\\|", 6);
                if (g.length < 4) continue;
                if (!aliasWant.equals(g[1])) continue;   // 只算这把钥匙的
                boolean okg = !(g.length > 4 && "0".equals(g[4]));
                if (okg) okN++; else failN++;
                long tg = 0;
                try { tg = Long.parseLong(g[0]); } catch (Throwable ignoredTg) { }
                if (tg > lastTs) lastTs = tg;
            }
            String statTxt;
            if (okN == 0 && failN == 0) statTxt = "这把钥匙本机还没签过包";
            else statTxt = "本机用它签过 " + okN + " 次" + (failN > 0 ? " · 失败 " + failN + " 次" : "")
                    + (lastTs > 0 ? " · 最近 " + timeFull(lastTs) : "");
            TextView kst = tv(statTxt, 10, failN > 0 ? C_AMBER : C_MUTED);
            kst.setPadding(0, dp(4), 0, 0);
            keyCard.addView(kst);
        } catch (Throwable ignoredKst) { }

        LinearLayout kbtns = new LinearLayout(this);
        kbtns.setOrientation(LinearLayout.HORIZONTAL);
        kbtns.setPadding(0, dp(4), 0, 0);
        kbtns.addView(linkBtn("🗂 换一把", new View.OnClickListener() {
            @Override public void onClick(View v) { pickVaultKey(); }
        }), new LinearLayout.LayoutParams(0, WRAP, 1f));
        kbtns.addView(linkBtn("🔄 用本机密钥", new View.OnClickListener() {
            @Override public void onClick(View v) {
                signKeySource = null;
                signOutBytes = null; signOutFp = null; signOutInfo = null; signPrecheck = null; signPrecheck = null;
                render(PAGE_SIGN);
            }
        }), new LinearLayout.LayoutParams(0, WRAP, 1f));
        kbtns.addView(linkBtn("⚙️ 管理", new View.OnClickListener() {
            @Override public void onClick(View v) { render(PAGE_KEY); }
        }), new LinearLayout.LayoutParams(0, WRAP, 1f));
        keyCard.addView(kbtns);
        p.addView(keyCard, cardLp());

        // v3.8.22：最近签过的源包，点一个直接选中（省得每次翻目录）
        loadRecentSrc();
        if (!recentSrc.isEmpty()) {
            LinearLayout rcard = card();
            rcard.addView(tv("🕘 最近签过的源包（最多 5 个，点一个直接选中）", 11, C_MUTED));
            for (final String rnRaw : new java.util.ArrayList<String>(recentSrc)) {
                final String rn = srcNameOf(rnRaw);
                long rts = srcTsOf(rnRaw);
                String label2 = "📦 " + rn + (rts > 0 ? "\n    上次签 " + timeFull(rts) + " → " + outNameFor(rn) : "");
                TextView rb = pill(label2, false, new View.OnClickListener() {
                    @Override public void onClick(View v) { pickRecentSrc(rn); }
                });
                rb.setTextSize(12);
                rb.setSingleLine(false);
                rb.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                rb.setPadding(dp(10), dp(4), dp(10), dp(4));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
                rlp.topMargin = dp(6);
                rcard.addView(rb, rlp);
            }
            p.addView(rcard, cardLp());
        }

        // ---- 选 APK ----
        LinearLayout step1 = card();
        step1.addView(sectionTitle("待签名的 APK"));
        if (signSrcName == null) {
            TextView none = tv("还没有选择文件", 13, C_MUTED);
            none.setPadding(0, 0, 0, dp(10));
            step1.addView(none);
        } else {
            TextView nm = tv(signSrcName, 13, C_TEXT);
            nm.setTextIsSelectable(true);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            step1.addView(nm);
            TextView sz = tv(sizeText(signSrcBytes == null ? 0 : signSrcBytes.length), 12, C_MUTED);
            sz.setPadding(0, dp(6), 0, dp(10));
            step1.addView(sz);
            // v3.8.21：同名产物已存在就明说，别让重签覆盖得不明不白
            if (signOutExistHint != null) {
                TextView ex = tv("⚠ 私钥目录里已有同名产物 " + outNameFor(signSrcName)
                        + "\n   " + signOutExistHint + " · 本次签名会同名覆盖（不想覆盖就点结果卡里的「另存为」）", 11, C_AMBER);
                ex.setPadding(0, dp(6), 0, dp(10));
                ex.setLineSpacing(dp(2), 1f);
                step1.addView(ex);
            }
            // v3.8.13①：选包即体检
            if (srcPrecheck != null) {
                TextView pc = tv(srcPrecheck, 11, C_MUTED);
                pc.setPadding(0, 0, 0, dp(10));
                pc.setLineSpacing(dp(2), 1f);
                step1.addView(pc);
            }
        }
        TextView pick = pill(signSrcName == null ? "📦 选择 APK 文件" : "🔄 换一个 APK", false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { startPickSignSrc(); }
                });
        step1.addView(pick, blockLp());

        // v3.8.13⑤：一次选多个包，依次签完落到同一目录
        TextView batch = pill("🗂 批量签名（勾选目录里的 APK）", false, new View.OnClickListener() {
            @Override public void onClick(View v) { showBatchPicker(); }
        });
        batch.setPadding(dp(10), dp(10), dp(10), dp(10));
        step1.addView(batch, blockLp());

        step1.addView(subHeadLocal("私钥口令（可留空）"));
        TextView hint = tv(signKeySource == null
                ? "本机已保存这把的口令，留空自动使用。"
                : "这条保险箱密钥自带口令，留空即可。", 11, C_MUTED);
        hint.setPadding(0, 0, 0, dp(8));
        step1.addView(hint);
        fSignPw = input("留空 = 用已保存的口令", "");
        fSignPw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        step1.addView(fSignPw, inputLp());
        p.addView(step1, cardLp());

        // ---- v3.8.7：保存位置状态条，一眼看出签完会不会自动落盘 ----
        boolean hasTree = savedTree() != null;
        LinearLayout dirCard = card();
        LinearLayout dh = new LinearLayout(this);
        dh.setOrientation(LinearLayout.HORIZONTAL);
        dh.setGravity(Gravity.CENTER_VERTICAL);
        boolean treeOk = hasTree && !saveTreeBroken;
        TextView dt = tv(treeOk ? "保存位置  ✅ 下载/码仓/私钥"
                        : (hasTree ? "保存位置  ⚠ 授权已失效，点右侧重新授权" : "保存位置  未授权"),
                12, treeOk ? C_GREEN_LT : C_AMBER);
        dh.addView(dt, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView dchg = tv(treeOk ? "换一处" : (hasTree ? "重新授权" : "去授权"), 12, C_GREEN_LT);
        dchg.setPadding(dp(8), dp(4), 0, dp(4));
        dchg.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickSaveTree(); }
        });
        dh.addView(dchg);
        dirCard.addView(dh);
        TextView dnote = tv(hasTree
                ? "签名完成后自动落到这个目录；授权失效时会提示重新授权。"
                : "进「下载 - 码仓」再点「使用此文件夹」；授权一次，以后每个签名包自动落盘。",
                11, C_MUTED);
        dnote.setPadding(0, dp(6), 0, 0);
        dnote.setLineSpacing(dp(2), 1f);
        dirCard.addView(dnote);
        // v3.8.28：目录里现在有什么——文件数 / 总体积 / 最近一个产物
        if (treeOk) {
            try {
                java.util.List<String[]> outs0 = listOutFiles();
                int apkN = 0, allN = outs0.size();
                long vol = 0, newestMt = 0;
                String newestNm = null;
                for (String[] oo : outs0) {
                    long sz0 = 0, mt0 = 0;
                    try { sz0 = Long.parseLong(oo[1]); } catch (Throwable ignoredSz) { }
                    try { mt0 = Long.parseLong(oo[2]); } catch (Throwable ignoredMt) { }
                    vol += sz0;
                    if (oo[0].toLowerCase(Locale.US).endsWith(".apk")) apkN++;
                    if (mt0 > newestMt) { newestMt = mt0; newestNm = oo[0]; }
                }
                String dirTxt = "目录里现在：" + apkN + " 个 APK / 共 " + allN + " 个文件 · 合计 " + sizeText(vol)
                        + (newestNm != null ? "\n最近改动：" + newestNm + "（" + timeFull(newestMt) + "）" : "");
                TextView dstat = tv(dirTxt, 10, C_MUTED);
                dstat.setPadding(0, dp(6), 0, 0);
                dstat.setLineSpacing(dp(2), 1f);
                dirCard.addView(dstat);
            } catch (Throwable ignoredStat) { }
        }
        // v3.8.18：把「签好的包在哪 / 怎么装」写成一张常驻说明，不再让用户靠猜
        TextView whereHelp = linkBtn("❓ 签好的包在哪、怎么装", new View.OnClickListener() {
            @Override public void onClick(View v) {
                shell("签好的包，就在这两个地方",
                        "① 本机固定目录（授权过就自动落盘）\n"
                        + "    /sdcard/Download/码仓/私钥/  ← 文件管理器里的「下载 / 码仓 / 私钥」\n"
                        + "    文件名规则：原名-signed.apk（同名会直接覆盖）\n\n"
                        + "② 签名完成后，本页结果卡里的「📲 直接安装这份签名包」\n"
                        + "    点它 = 直接把这份包装上，不用去翻目录\n\n"
                        + "怎么装才不会失败：\n"
                        + "  · 预检显示「签名一致」→ 直接覆盖装，原应用数据保留\n"
                        + "  · 预检显示「签名不一致」→ 系统必然报「安装失败」，必须先卸载已装的那个，再装这份\n"
                        + "  · 被 MIUI「频繁安装应用」拦下 → 点「📂 打开 下载/码仓/私钥」，在文件管理器里点这个 APK 也能装\n\n"
                        + "在电脑上装：adb install -r 「下载/码仓/私钥/原名-signed.apk」\n\n"
                        + "小提示：点「🚀 打开「X」」时 MIUI 第一次会问一次「想要打开 X，是否允许」，选「始终允许」之后就不再问。",
                        null, "📂 打开目录", 0, new Act() {
                            @Override public void run() { openSavedDir(); }
                        }, "知道了").show();
            }
        });
        p.addView(whereHelp, cardLp());

        TextView go = pill("🔏 开始签名", true, new View.OnClickListener() {
            @Override public void onClick(View v) { doSign(); }
        });
        p.addView(go, blockLp());

        if (signOutBytes != null) {
            LinearLayout res = card();
            LinearLayout rh = new LinearLayout(this);
            rh.setOrientation(LinearLayout.HORIZONTAL);
            rh.setGravity(Gravity.CENTER_VERTICAL);
            TextView rt = tv("签名完成", 14, C_GREEN_LT);
            rt.setTypeface(Typeface.DEFAULT_BOLD);
            rh.addView(rt, new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView rs = tv(sizeText(signOutBytes.length), 11, C_MUTED);
            rh.addView(rs);
            res.addView(rh);

            // v3.8.10：正文 + 预检行分开存，装好后只改预检行也能即时反映
            TextView ri = tv(signOutInfo + (signPrecheck == null ? "" : "\n" + signPrecheck), 11, C_MUTED);
            ri.setPadding(0, dp(8), 0, 0);
            ri.setLineSpacing(dp(3), 1f);
            res.addView(ri);

            if (signSavedTo != null) {
                final TextView rsaved = tv("已自动存到  「下载/" + signSavedTo + "」", 11, C_GREEN_LT);
                rsaved.setPadding(0, dp(8), 0, 0);
                rsaved.setTextIsSelectable(true);
                // v3.8.12：点一下就把路径复制走
                rsaved.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { copyText("下载/" + signSavedTo); }
                });
                rsaved.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { copyText("下载/" + signSavedTo); return true; }
                });
                res.addView(rsaved);
            } else if (savedTree() == null) {
                TextView rno = tv("未授权固定目录；点下面「存到 下载/码仓/私钥」授权一次，之后自动落盘", 11, C_AMBER);
                rno.setPadding(0, dp(8), 0, 0);
                res.addView(rno);
            }

            // v3.8.13③：保存目录授权被回收时，给一条直达的重授权入口
            if (saveTreeBroken || savedTree() == null) {
                TextView warn = tv(saveTreeBroken
                        ? "⚠ 保存目录的授权已失效（可能重启或清理过存储），点下面「重新授权」再签一次就能自动落盘"
                        : "ℹ 还没授权固定目录；授权一次之后每个签名包都自动落盘", 11, C_AMBER);
                warn.setPadding(0, dp(8), 0, 0);
                warn.setLineSpacing(dp(2), 1f);
                res.addView(warn);
            }

            res.addView(subHeadLocal("证书 SHA-256"));
            res.addView(monoText(signOutFp));

            // v3.8.18：一句话回答「签名好的包到底在哪」——给绝对路径，点/长按即复制
            final String absPath = "/sdcard/Download/" + (signSavedTo != null ? signSavedTo : outFileName());
            TextView rwhere = tv("安装包位置  " + absPath, 11, C_GREEN_LT);
            rwhere.setPadding(0, dp(6), 0, 0);
            rwhere.setLineSpacing(dp(2), 1f);
            rwhere.setTextIsSelectable(true);
            rwhere.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { copyText(absPath); }
            });
            res.addView(rwhere);

            // v3.8.0：先给「直接安装」——不用去文件管理器翻，装完的包就在这
            // v3.8.18：签名与本机已装不一致时，文案直接点明「要先卸载」，点了必然失败的路不再装作能走
            final boolean canOverwrite = signedMatchesInstalled();
            String instLabel;
            if (canOverwrite) {
                instLabel = installedPkg != null
                        ? "📲 覆盖安装这份签名包（签名与本机一致，数据保留）"
                        : "📲 直接安装这份签名包";
            } else {
                String lp = null;
                try {
                    ApkMeta om = metaOf(signOutBytes);
                    lp = om == null || om.pkg == null ? null : appLabelOf(om.pkg);
                } catch (Throwable ignoredLp) { }
                instLabel = "🧹 先卸载已装的「" + (lp == null ? "同名应用" : lp) + "」再装（签名不一致）";
            }
            TextView inst = pill(instLabel, true, new View.OnClickListener() {
                @Override public void onClick(View v) { installSigned(); }
            });
            inst.setPadding(dp(10), dp(10), dp(10), dp(10));
            res.addView(inst, blockLp());

            // v3.8.13② / v3.8.18：本机真装上了这一份，就直接给「打开 App」（签完当场也判，不再只在 onResume）
            if (installedPkg != null) {
                TextView openApp = pill("🚀 打开「" + appLabelOf(installedPkg) + "」", false,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) { openInstalledApp(installedPkg); }
                        });
                openApp.setPadding(dp(10), dp(10), dp(10), dp(10));
                res.addView(openApp, blockLp());
            }

            // v3.8.27：同名产物已存在时，给「不覆盖」的另存出路（默认仍是覆盖，符合原有习惯）
            if (signOutExistHint != null) {
                final String altName = freeOutName(outNameFor(signSrcName));
                TextView saveAlt = pill("🗂 不覆盖，另存为 " + altName, false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (signOutBytes == null) { toast("还没有签名结果"); return; }
                        if (savedTree() == null) { toast("先授权保存目录（点上面的「存到 下载/码仓/私钥」）"); return; }
                        try {
                            String where = saveBytesToFixed(altName, signOutBytes);
                            toast("✅ 已另存：" + where);
                            shell("已另存", "文件位置：下载 / " + where
                                    + "\n\n原来的同名包没被覆盖，两份都在私钥目录里。", null, "知道了", 0, null, null).show();
                        } catch (final Throwable e) {
                            errDialog("另存失败", String.valueOf(e.getMessage()) + "\n可改用「另存为…（自己选目录）」");
                        }
                    }
                });
                saveAlt.setPadding(dp(10), dp(10), dp(10), dp(10));
                res.addView(saveAlt, blockLp());
            }

            TextView saveFix = pill("💾 存到 下载/码仓/私钥", true, new View.OnClickListener() {
                @Override public void onClick(View v) { startSaveToFixed(); }
            });
            saveFix.setPadding(dp(10), dp(10), dp(10), dp(10));
            res.addView(saveFix, blockLp());

            // v3.8.11：问「安装包在哪」的一步到位入口
            TextView openDir = pill("📂 打开 下载/码仓/私钥", false, new View.OnClickListener() {
                @Override public void onClick(View v) { openSavedDir(); }
            });
            openDir.setPadding(dp(10), dp(10), dp(10), dp(10));
            res.addView(openDir, blockLp());

            TextView save = pill("🗂 另存为…（自己选目录）", false, new View.OnClickListener() {
                @Override public void onClick(View v) { startSaveSigned(); }
            });
            save.setPadding(dp(10), dp(10), dp(10), dp(10));
            res.addView(save, blockLp());

            res.addView(tv("「存到 下载/码仓/私钥」只需授权一次，之后每个签名包都自动落到这个目录。"
                    + "点「直接安装」则用系统安装器打开；若预检提示签名不同或版本回退，先卸载旧版再装。"
                    + "被系统「频繁安装应用」拦下时，点「📂 打开」到目录里手动点这个包也能装。",
                    11, C_MUTED));
            p.addView(res, cardLp());
        }

        return p;
    }

    void startPickSignSrc() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, REQ_SIGN_SRC); }
        catch (Throwable t) { errDialog("无法打开文件选择器", String.valueOf(t.getMessage())); }
    }

    /** v3.8.0：文件名清洗（冒号等字符在 Android/SAF 里会报错或被截断） */
    static String safeName(String n) {
        if (n == null || n.length() == 0) n = "signed.apk";
        n = n.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (n.length() == 0) n = "signed.apk";
        return n;
    }

    /** v3.8.21：同名产物在私钥目录里是否已存在——存在就返回「体积 · 时间」 */
    /** v3.8.22：统一取「下载/码仓/私钥」目录 Uri；未授权或读不到返回 null */
    Uri outDirUri() {
        if (savedTree() == null) return null;
        try {
            Uri tree = Uri.parse(savedTree());
            String did = prefs().getString("saveDirId", null);
            if (did != null) return android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, did);
            String docId = android.provider.DocumentsContract.getTreeDocumentId(tree);
            Uri root = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId);
            Uri d1 = SUB1.equals(docName(root)) ? root : childDir(root, SUB1);
            return childDir(d1, SUB2);
        } catch (Throwable ignored) { return null; }
    }

    /** v3.8.22：源包目录「下载/码仓」（最近签过的源包从这里找回） */
    Uri srcDirUri() {
        if (savedTree() == null) return null;
        try {
            Uri tree = Uri.parse(savedTree());
            String docId = android.provider.DocumentsContract.getTreeDocumentId(tree);
            Uri root = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId);
            return SUB1.equals(docName(root)) ? root : childDir(root, SUB1);
        } catch (Throwable ignored) { return null; }
    }

    /** v3.8.22：列出私钥目录里的文件 [名, 体积, 修改时间] */
    java.util.List<String[]> listOutFiles() {
        java.util.List<String[]> out = new java.util.ArrayList<String[]>();
        Uri d2 = outDirUri();
        if (d2 == null) return out;
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(
                    android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                            d2, android.provider.DocumentsContract.getDocumentId(d2)),
                    new String[]{android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            android.provider.DocumentsContract.Document.COLUMN_SIZE,
                            android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED},
                    null, null, null);
            if (c != null) {
                while (c.moveToNext()) {
                    String nm = c.getString(0);
                    if (nm == null) continue;
                    out.add(new String[]{nm, String.valueOf(c.isNull(1) ? 0L : c.getLong(1)),
                            String.valueOf(c.isNull(2) ? 0L : c.getLong(2))});
                }
            }
        } catch (Throwable ignored) {
        } finally { if (c != null) c.close(); }
        return out;
    }

    /** v3.8.22：把私钥目录里某个产物拉到 cache/out 再交给壳内 OutProvider 安装 */
    void installOutFile(final String fn) {
        if (savedTree() == null) { toast("还没授权保存目录，先去「签名 APK → 存到 下载/码仓/私钥」授权一次"); return; }
        final Uri d2 = outDirUri();
        if (d2 == null) { toast("读不到 下载/码仓/私钥"); return; }
        final Uri f = childFile(d2, fn);
        if (f == null) {
            errDialog("目录里找不到这个包",
                    "下载/码仓/私钥/" + fn + " 不在了。\n可能被删除、改名，或被系统清理掉了。\n"
                            + "可以重新签一次，或到目录里确认实际文件名。");
            return;
        }
        toast("正在读取 " + fn + " …");
        new Thread(new Runnable() { @Override public void run() {
            try {
                byte[] data = readAll(f);
                java.io.File dir = new java.io.File(getCacheDir(), "out");
                if (!dir.exists()) dir.mkdirs();
                for (java.io.File old : dir.listFiles()) {
                    if (old.getName().toLowerCase(Locale.US).endsWith(".apk")) old.delete();
                }
                final java.io.File t = new java.io.File(dir, fn);
                writeAll(t, data);
                final byte[] keep = data;
                runOnUiThread(new Runnable() { @Override public void run() { preInstallCheck(t.getName(), keep, t); } });
            } catch (final Throwable e) {
                runOnUiThread(new Runnable() { @Override public void run() {
                    errDialog("读取产物失败", String.valueOf(e.getMessage()));
                } });
            }
        } }).start();
    }

    /** v3.8.24：装之前先把「能不能装上」说清楚，别等系统报一句看不懂的失败 */
    void preInstallCheck(final String fn, final byte[] data, final java.io.File staged) {
        StringBuilder sb = new StringBuilder();
        boolean canGo = true;
        // ① 安装未知应用权限
        boolean grant = true;
        try { grant = android.os.Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls(); }
        catch (Throwable ignored) { }
        sb.append(grant ? "✅ 已允许本应用安装应用\n" : "⚠ 还没允许本应用安装应用，点「继续」会先跳授权页\n");
        // ② 签名 / 版本
        ApkMeta am = null;
        try { am = metaOf(data); } catch (Throwable ignoredM) { }
        if (am != null && am.err == null) {
            ApkMeta in = null;
            try { in = installedOf(am.pkg); } catch (Throwable ignoredI) { }
            if (in == null) {
                sb.append("✅ 本机还没装 ").append(am.pkg).append("，可以直接装\n");
            } else {
                boolean same = in.cert != null && am.cert != null && in.cert.equalsIgnoreCase(am.cert);
                if (same) {
                    sb.append("✅ 本机已装的「").append(appLabelOf(am.pkg))
                      .append("」和这份签名一致，覆盖安装会保留数据\n");
                } else {
                    canGo = false;
                    sb.append("⚠ 本机已装的「").append(appLabelOf(am.pkg)).append("」是另一个签名（已装 ")
                      .append(in.cert == null ? "?" : in.cert).append(" / 这份 ")
                      .append(am.cert == null ? "?" : am.cert)
                      .append("）\n   → 系统一定拒绝覆盖，只能先卸载再装（会清掉它的数据）\n");
                }
                if (am.vc >= 0 && in.vc >= 0 && am.vc < in.vc) {
                    canGo = false;
                    sb.append("⚠ 这份是 ").append(am.ver).append("（").append(am.vc)
                      .append("），低过已装的 ").append(in.ver).append("（").append(in.vc)
                      .append("），系统会拦版本回退\n");
                }
            }
            sb.append("\n包名  ").append(am.pkg).append("\n版本  ").append(am.ver)
              .append("（").append(am.vc).append("）\n文件  ").append(fn);
        } else {
            sb.append("⚠ 读不出这个包的包信息（").append(am == null ? "?" : am.err)
              .append("），可能不是标准 APK\n文件  ").append(fn);
        }
        shell("装之前先看一眼", sb.toString(), null, canGo ? "继续安装" : "仍要继续", 0, new Act() {
            @Override public void run() { installStaged(staged, data); }
        }, "取消").show();
    }

    /** v3.8.22：把 cache/out 里现成的 apk 交给安装器（与签名后直装同一套逻辑） */
    void installStaged(final java.io.File f, byte[] data) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                toast("请把「允许来自此来源的应用」打开，返回后再点一次安装");
                try {
                    Intent s = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName()));
                    s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(s);
                } catch (Throwable e) {
                    errDialog("打不开授权页", "请手动到 设置 → 应用 → 码仓钥匙箱 → 安装未知应用。\n原始信息：" + e);
                }
                return;
            }
        } catch (Throwable ignored) { }
        try {
            Uri u = Uri.parse("content://com.macang.keyvault.out/out/" + Uri.encode(f.getName()));
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            ApkMeta tm = metaOf(data);
            if (tm != null && tm.err == null) {
                pendingPkg = tm.pkg;
                pendingFp = tm.cert;
                pendingInstalling = true;
                pendingSince = System.currentTimeMillis();
                pendingAutoInstall = false;
                pendingNotified = false;
            }
            persistPending();
            startActivity(i);
            toast("已交给系统安装器：" + f.getName());
        } catch (final Throwable t) {
            errDialog("拉起安装器失败",
                    "本机可能没开启「安装未知应用」权限，或系统安装器不接受该文件。\n"
                            + "可用「📂 打开产物目录」后用文件管理器点开安装。\n原始信息：" + t);
        }
    }

    /** v3.8.22：记下最近签过的源包名（最多 3 个，持久化） */
    void pushRecentSrc(String name) {
        if (name == null || name.length() == 0) return;
        if (recentSrc == null) recentSrc = new java.util.ArrayList<String>();
        // v3.8.26：最多 5 个，每条带上「上次签的时间」，同名只留最新
        if (recentSrc == null) recentSrc = new java.util.ArrayList<String>();
        for (int i = recentSrc.size() - 1; i >= 0; i--) {
            if (srcNameOf(recentSrc.get(i)).equals(name)) recentSrc.remove(i);
        }
        recentSrc.add(0, name + "|" + System.currentTimeMillis());
        while (recentSrc.size() > 5) recentSrc.remove(recentSrc.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String s : recentSrc) { if (sb.length() > 0) sb.append("\n"); sb.append(s); }
        prefs().edit().putString("recentSrc", sb.toString()).apply();
    }

    void loadRecentSrc() {
        if (recentSrc == null) recentSrc = new java.util.ArrayList<String>();
        if (!recentSrc.isEmpty()) return;
        String raw = prefs().getString("recentSrc", "");
        for (String l : raw.split("\n")) if (l.trim().length() > 0) recentSrc.add(l.trim());
    }

    String existingOutInfo(String fn) {

        if (fn == null || savedTree() == null) return null;
        try {
            Uri d2 = outDirUri();
            if (d2 == null) return null;
            Uri f = childFile(d2, fn);
            if (f == null) return null;
            android.database.Cursor c = null;
            try {
                c = getContentResolver().query(f, new String[]{
                        android.provider.DocumentsContract.Document.COLUMN_SIZE,
                        android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null);
                if (c != null && c.moveToNext()) {
                    long sz = c.isNull(0) ? 0 : c.getLong(0);
                    long mt = c.isNull(1) ? 0 : c.getLong(1);
                    return sizeText(sz) + (mt > 0 ? " · " + timeFull(mt) : "");
                }
            } finally { if (c != null) c.close(); }
        } catch (Throwable ignored) { }
        return null;
    }

    /** v3.8.26：recentSrc 存 "name|ts"，取名字时兼容旧格式（无 |） */
    String srcNameOf(String rec) {
        if (rec == null) return "";
        int i = rec.lastIndexOf('|');
        if (i > 0 && i < rec.length() - 1) {
            String tail = rec.substring(i + 1);
            boolean num = tail.length() > 0;
            for (int k = 0; k < tail.length(); k++) if (!Character.isDigit(tail.charAt(k))) { num = false; break; }
            if (num) return rec.substring(0, i);
        }
        return rec;
    }

    long srcTsOf(String rec) {
        if (rec == null) return 0;
        int i = rec.lastIndexOf('|');
        if (i <= 0 || i >= rec.length() - 1) return 0;
        try { return Long.parseLong(rec.substring(i + 1)); } catch (Throwable t) { return 0; }
    }

    /** v3.8.22：从「下载/码仓」里找回上次签过的源包 */
    void pickRecentSrc(String nm) {
        Uri d1 = srcDirUri();
        if (d1 == null) { toast("还没授权保存目录"); return; }
        Uri f = childFile(d1, nm);
        if (f == null) {
            toast("「下载/码仓」里找不到 " + nm + "，已从最近列表移除");
            loadRecentSrc();
            for (int i = recentSrc.size() - 1; i >= 0; i--) {
                if (srcNameOf(recentSrc.get(i)).equals(nm)) recentSrc.remove(i);
            }
            StringBuilder sb = new StringBuilder();
            for (String s : recentSrc) { if (sb.length() > 0) sb.append("\n"); sb.append(s); }
            prefs().edit().putString("recentSrc", sb.toString()).apply();
            render(PAGE_SIGN);
            return;
        }
        onSignSrcPicked(f);
    }

    void onSignSrcPicked(Uri uri) {
        try {
            byte[] all = readAll(uri);
            String name = displayNameOf(uri);
            if (all.length < 1024) throw new IllegalArgumentException("文件只有 " + all.length + " B，不像 APK");
            if (!(all[0] == 'P' && all[1] == 'K')) {
                throw new IllegalArgumentException("开头不是 PK，这不是 ZIP/APK 结构");
            }
            signSrcBytes = all;
            signSrcName = safeName(name);
            // v3.8.22：记进「最近签过的源包」
            pushRecentSrc(signSrcName);
            signOutExistHint = existingOutInfo(outNameFor(signSrcName));
            signOutBytes = null;
            signOutFp = null;
            signOutInfo = null;
            signPrecheck = null;
            installedPkg = null;
            // v3.8.13①：选完就体检，免得签完才发现装不上
            srcPrecheck = null;
            try {
                ApkMeta pm = metaOf(all);
                if (pm != null && pm.err == null) {
                    srcPrecheck = metaLine(all);
                    // v3.8.13⑥：这个包上次用哪把密钥，自动带回来
                    String remember = prefs().getString("keyOf:" + pm.pkg, null);
                    if (remember != null) {
                        if ("__local__".equals(remember)) signKeySource = null;
                        else if (!remember.equals(signKeySource)) signKeySource = remember;
                    }
                } else if (pm != null) {
                    srcPrecheck = "预检  读不出这个 APK 的包信息（" + pm.err + "），可能不是标准 APK";
                }
            } catch (Throwable ignoredPc) { }
            render(PAGE_SIGN);
        } catch (final Throwable t) {
            errDialog("读取失败", String.valueOf(t.getMessage()));
        }
    }

    void pickVaultKey() {
        final List<Vault.Entry> list = vault.keystoreEntries();
        if (list.isEmpty()) {
            shell("保险箱里还没有密钥",
                    "先到「口令保险箱」点「🔑 存入当前密钥」，把一把 keystore 存进去，再回来选。",
                    null, "去保险箱", 0, new Act() {
                        @Override public void run() { render(PAGE_VAULT); }
                    }, "取消").show();
            return;
        }
        final String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) names[i] = list.get(i).name;
        final int[] pick = {-1};
        listDialog("选择签名用的私钥", null, names, pick, new Act() {
            @Override public void run() {
                int w = pick[0];
                if (w < 0) return;
                signKeySource = names[w];
                signOutBytes = null; signOutFp = null; signOutInfo = null; signPrecheck = null; signPrecheck = null;
                render(PAGE_SIGN);
            }
        }).show();
    }

    void doSign() {
        if (signSrcBytes == null) {
            errDialog("还没有选 APK", "先在①里选择一个 APK 文件。");
            return;
        }

        byte[] ks;
        String pass;
        String typed = fSignPw == null ? "" : fSignPw.getText().toString().trim();

        if (signKeySource == null) {
            if (!vault.hasKeystore()) {
                errDialog("本机没有密钥", "先到「生成新密钥」生成一把，或在「导出与备份」里导入 keystore。");
                return;
            }
            ks = vault.readKeystore();
            pass = typed.length() > 0 ? typed : vault.password();
        } else {
            String[] kp = vault.readKeystoreEntry(signKeySource);
            if (kp == null) {
                errDialog("条目已失效", "保险箱里找不到这条密钥库，请重新选择。");
                return;
            }
            ks = Base64.decode(kp[0], Base64.NO_WRAP);
            pass = typed.length() > 0 ? typed : kp[1];
        }
        if (pass == null || pass.length() == 0) {
            errDialog("需要口令", "请手动输入这把私钥的口令。");
            return;
        }

        final byte[] src = signSrcBytes;
        final byte[] ksBytes = ks;
        final String passWord = pass;
        final String aliasHint = signKeySource == null ? vault.alias() : null;
        final Dialog busy = busyDialog("正在本机签名…");
        busy.show();

        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    X509Gen.Result r = X509Gen.inspect(ksBytes, passWord, aliasHint);
                    long t0 = System.currentTimeMillis();
                    byte[] out = ApkSigner.sign(src, r.privateKey, r.certificate);
                    long ms = System.currentTimeMillis() - t0;

                    final byte[] fOut = out;
                    final String fFp = r.fingerprintSha256();
                    String srcSig = "无";
                    try { srcSig = ApkSigner.existingSignature(src); } catch (Throwable ignored) { }
                    String mline = "";
                    try {
                        signPrecheck = metaLine(out);
                        ApkMeta im0 = metaOf(out) == null ? null : installedOf(metaOf(out).pkg);
                        precheckInstFp = im0 == null ? null : im0.cert;
                    } catch (Throwable ignoredM) { }
                    final String fInfo = "输入  " + sizeText(src.length)
                            + "\n输出  " + sizeText(out.length)
                            + "\n耗时  " + ms + " ms"
                            + "\n方案  v2（Android 7.0+）"
                            + "\n别名  " + r.alias
                            + "\n私钥  " + (signKeySource == null ? "本机当前密钥" : "保险箱 · " + signKeySource)
                            + "\n原包签名  " + ("无".equals(srcSig) ? "无（新签）" : srcSig + " → 已覆盖重签")
                            + mline;
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            signOutBytes = fOut;
                            if (signPrecheck == null) { try { signPrecheck = metaLine(fOut); } catch (Throwable ignoredPc) { } }
                            signOutFp = fFp;
                            signOutInfo = fInfo;
                            signSavedTo = null;
                            boolean isApk = false;
                            try { ApkMeta tm = metaOf(fOut); isApk = tm != null && tm.err == null; } catch (Throwable ignoredApk) { }
                            // v3.8.13⑥：记住「这个包用哪把密钥签的」，下次自动选回
                            try {
                                ApkMeta km = metaOf(fOut);
                                if (km != null && km.pkg != null) {
                                    prefs().edit().putString("keyOf:" + km.pkg,
                                            signKeySource == null ? "__local__" : signKeySource).apply();
                                }
                            } catch (Throwable ignoredKey) { }
                            if (isApk && savedTree() != null) {
                                try {
                                    signSavedTo = saveToFixedDir();
                                    saveTreeBroken = false;
                                } catch (final Throwable eAuto) {
                                    // v3.8.9：目录授权被系统回收（重启 / 清理存储）时清掉失效授权并提示重新授权
                                    String em = String.valueOf(eAuto);
                                    if (eAuto instanceof SecurityException || eAuto instanceof IllegalArgumentException
                                            || em.contains("Permission") || em.contains("denied")) {
                                        prefs().edit().remove("saveTree").apply();
                                        saveTreeBroken = true;
                                        toast("保存目录授权已失效，点「重新授权」再试");
                                    }
                                }
                            }
                            try {
                                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                                byte[] d = md.digest(fOut);
                                StringBuilder hx = new StringBuilder();
                                for (byte b : d) hx.append(String.format("%02x", b));
                                String base = signSrcName == null ? "signed.apk" : signSrcName;
                                addReleaseRecord(fFp, base, fOut.length, hx.toString(), "");
                                addSignLog(signKeySource == null ? "本机当前密钥" : "保险箱·" + signKeySource,
                                        pkgNameOf(fOut), outNameFor(base));
                            } catch (Exception ignored) {}
                            // v3.8.18：签完当场就判「本机已装且一致」，结果卡才会出现「打开 App」
                            syncInstalledPill();
                            render(PAGE_SIGN);
                            toast(signSavedTo != null ? "✅ 签名完成，已自动存到 下载/" + signSavedTo : "✅ 签名完成");
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            String m = String.valueOf(t.getMessage());
                            String low = m.toLowerCase(Locale.US);
                            if (low.contains("password") || low.contains("padding")
                                    || low.contains("mac check") || low.contains("integrity")) {
                                m = "口令不对，或这把 keystore 与本机保存的口令不匹配。\n原始信息：" + m;
                            }
                            addSignLog(signKeySource == null ? "本机当前密钥" : "保险箱·" + signKeySource,
                                    "-", "-", false, m);
                            errDialog("签名失败", m);
                        }
                    });
                }
            }
        }).start();
    }

    // ================= v3.8.14：目录内多选批量签名 =================

    static class ApkItem {
        String name; Uri uri; long size;
        ApkItem(String n, Uri u, long s) { name = n; uri = u; size = s; }
    }

    /** 递归扫两层子目录，收集 .apk（v3.8.18：原只扫一层，私钥/二级目录里的包扫不到） */
    void scanApks(Uri dir, java.util.List<ApkItem> out, int depth) {
        Uri children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                dir, android.provider.DocumentsContract.getDocumentId(dir));
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(children, new String[]{
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                    android.provider.DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
            if (c == null) return;
            while (c.moveToNext()) {
                String id = c.getString(0);
                String nm = c.getString(1) == null ? "" : c.getString(1);
                String mime = c.getString(2) == null ? "" : c.getString(2);
                long sz = c.isNull(3) ? 0 : c.getLong(3);
                Uri u = android.provider.DocumentsContract.buildDocumentUriUsingTree(dir, id);
                if (DIR_MIME.equals(mime)) {
                    if (depth < 2) scanApks(u, out, depth + 1);   // v3.8.18：两层子目录都扫，私钥/二级目录里的包不会再漏
                    continue;
                }
                if (nm.toLowerCase(Locale.US).endsWith(".apk")) out.add(new ApkItem(nm, u, sz));
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
    }

    /** v3.8.19：勾选行的统一文案——大小 + 将产出的文件名（重签覆盖关系一眼可见） */
    String batchRowText(ApkItem it, boolean on) {
        StringBuilder sb = new StringBuilder();
        sb.append(on ? "☑  " : "☐  ").append(it.name).append("\n     ").append(sizeText(it.size));
        if (it.size <= 0) sb.append("   ⚠ 空文件（多半是上次写失败的残留）");
        String prod = outNameFor(it.name);
        boolean selfIsProduct = it.name.toLowerCase(Locale.US).endsWith("-signed.apk");
        sb.append("\n     → ").append(prod);
        if (selfIsProduct) sb.append("（本身已是产物，重签=同名覆盖）");
        return sb.toString();
    }

    /**
     * v3.8.19：批量签名前先预检——把「签完也装不上」和「已经是产物」的包先挑出来，
     * 不再等签完才在结果里看到一串 ✗。
     */
    void startBatch(final java.util.List<Uri> uris) {
        if (uris == null || uris.isEmpty()) { toast("没有要签的包"); return; }
        final Dialog busy = busyDialog("正在预检 " + uris.size() + " 个包…");
        busy.show();
        new Thread(new Runnable() {
            @Override public void run() {
                final java.util.List<Uri> okList = new java.util.ArrayList<Uri>();
                final java.util.List<String> conflicts = new java.util.ArrayList<String>();
                final java.util.List<String> skipped = new java.util.ArrayList<String>();
                // v3.8.19：预检必须按「签完之后是谁」来判——产物一定是本机密钥签的，
                // 所以拿本机密钥证书短指纹去比已装，而不是拿源包自己的证书（那会把能签的包误判成装不上）
                String myShort = null;
                try {
                    byte[] ks2 = null;
                    String pw2 = null;
                    String typed2 = fSignPw == null ? "" : fSignPw.getText().toString().trim();
                    if (signKeySource == null) {
                        if (vault.hasKeystore()) {
                            ks2 = vault.readKeystore();
                            pw2 = typed2.length() > 0 ? typed2 : vault.password();
                        }
                    } else {
                        String[] kp2 = vault.readKeystoreEntry(signKeySource);
                        if (kp2 != null) {
                            ks2 = Base64.decode(kp2[0], Base64.NO_WRAP);
                            pw2 = typed2.length() > 0 ? typed2 : kp2[1];
                        }
                    }
                    if (ks2 != null && pw2 != null && pw2.length() > 0) {
                        X509Gen.Result rr = X509Gen.inspect(ks2, pw2, signKeySource == null ? vault.alias() : null);
                        myShort = shortFp(rr.fingerprintSha256().replace(":", ""));
                    }
                } catch (Throwable ignoredFp) { }
                for (Uri u : uris) {
                    String nm = "?";
                    try {
                        nm = safeName(displayNameOf(u));
                        byte[] b = readAll(u);
                        if (b == null || b.length < 1024 || !(b[0] == 'P' && b[1] == 'K')) {
                            conflicts.add(nm + "：读不出 APK 结构");
                            continue;
                        }
                        if (nm.toLowerCase(Locale.US).endsWith("-signed.apk")) {
                            skipped.add(nm);
                            continue;
                        }
                        ApkMeta pm = metaOf(b);
                        if (pm == null || pm.err != null) {
                            conflicts.add(nm + "：读不出包信息（不是标准 APK）");
                            continue;
                        }
                        ApkMeta in = installedOf(pm.pkg);
                        boolean conflict = false, downgrade = false;
                        if (in != null) {
                            if (myShort != null && in.cert != null && in.cert.length() > 0) {
                                conflict = !in.cert.equalsIgnoreCase(myShort);
                            } else {
                                String r0 = judgeInstall(pm, in);
                                conflict = "conflict".equals(r0);
                                downgrade = "downgrade".equals(r0);
                            }
                            if (!conflict && pm.vc >= 0 && in.vc >= 0 && pm.vc < in.vc) downgrade = true;
                        }
                        if (conflict) {
                            conflicts.add(nm + "：本机已装的「" + appLabelOf(pm.pkg) + "」是别的证书（" + in.cert
                                    + "），用本机密钥签完（" + (myShort == null ? "?" : myShort) + "）仍不一致，只能先卸载再装");
                        } else if (downgrade) {
                            conflicts.add(nm + "：版本低于已装的 " + in.ver + "，系统会拦版本回退");
                        } else {
                            okList.add(u);
                        }
                    } catch (Throwable e) {
                        conflicts.add(nm + "：" + diagOf(e));
                    }
                }
                ui.post(new Runnable() {
                    @Override public void run() {
                        busy.dismiss();
                        if (conflicts.isEmpty() && skipped.isEmpty()) { signBatch(uris); return; }
                        showBatchPlan(okList, conflicts, skipped, uris);
                    }
                });
            }
        }).start();
    }

    /** v3.8.19：批量预检结果——只签能装的 / 全部照签 / 取消 */
    void showBatchPlan(final java.util.List<Uri> okList, final java.util.List<String> conflicts,
                       final java.util.List<String> skipped, final java.util.List<Uri> all) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(16));
        box.setBackground(bg(C_CARD2, dp(18), C_BORDER, dp(1)));
        TextView ttl = tv("批量预检 · 签之前先看清楚", 15, C_TEXT);
        ttl.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(ttl);

        TextView basis = tv("判定依据：签出来的包一定用本机密钥，所以拿「本机密钥证书」比本机已装证书。", 10, C_MUTED);
        basis.setPadding(0, dp(6), 0, 0);
        box.addView(basis);
        TextView cnt = tv("能装 " + okList.size() + " 个 · 装不上 " + conflicts.size()
                + " 个 · 已是产物 " + skipped.size() + " 个", 12,
                conflicts.isEmpty() && skipped.isEmpty() ? C_GREEN_LT : C_AMBER);
        cnt.setPadding(0, dp(8), 0, 0);
        box.addView(cnt);

        if (!conflicts.isEmpty()) {
            StringBuilder sb = new StringBuilder("会失败（签名冲突 / 版本回退 / 文件不对）：\n");
            for (String c : conflicts) sb.append("⚠ ").append(c).append("\n");
            TextView t = tv(sb.toString(), 11, C_RED);
            t.setPadding(0, dp(8), 0, 0);
            t.setLineSpacing(dp(3), 1f);
            box.addView(t);
        }
        if (!skipped.isEmpty()) {
            StringBuilder sb = new StringBuilder("已经是产物，再签只是同名覆盖：\n");
            for (String sk : skipped) sb.append("⏭ ").append(sk).append("\n");
            TextView t = tv(sb.toString(), 11, C_AMBER);
            t.setPadding(0, dp(8), 0, 0);
            t.setLineSpacing(dp(3), 1f);
            box.addView(t);
        }

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dp(14), 0, 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        TextView only = pill("只签能装的 " + okList.size() + " 个", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (okList.isEmpty()) { toast("能装的是 0 个：先卸载冲突应用，或换一个包"); return; }
                signBatch(okList);
            }
        });
        btns.addView(only, blp);
        btns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(44)));
        final boolean hasBad = !conflicts.isEmpty();
        TextView allGo = pill(hasBad ? "仍要全签（" + conflicts.size() + " 个会失败）" : "全部照签", false,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (!hasBad) { signBatch(all); return; }
                shell("确定全部照签？", "其中 " + conflicts.size() + " 个是预检判过「装不上」的：签出来照样落盘，"
                        + "但装的时候系统会拦（签名冲突要先卸载、版本回退要等正式版更高）。",
                        null, "仍然要签", 0, new Act() {
                            @Override public void run() { signBatch(all); }
                        }, "取消").show();
            }
        });
        btns.addView(allGo, blp);
        box.addView(btns);

        // v3.8.27：预检结论落成 CSV，签之前先留一份「哪些装不上、为什么」
        TextView exp = linkBtn("📤 导出预检清单 CSV", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    StringBuilder sb = new StringBuilder("文件名,结论,说明\n");
                    java.util.Set<String> badNames = new java.util.HashSet<String>();
                    for (String c : conflicts) {
                        int idx = c.indexOf("：");
                        String nmC = idx > 0 ? c.substring(0, idx) : c;
                        String whyC = idx > 0 ? c.substring(idx + 1) : c;
                        badNames.add(nmC);
                        sb.append("\"").append(nmC.replace("\"", "'")).append("\",\"装不上\",\"")
                          .append(whyC.replace("\"", "'").replace("\n", " ")).append("\"\n");
                    }
                    for (String sk : skipped) {
                        sb.append("\"").append(sk.replace("\"", "'")).append("\",\"已是产物\",\"再签只是同名覆盖\"\n");
                    }
                    for (Uri u : all) {
                        String nmA = null;
                        try { nmA = displayNameOf(u); } catch (Throwable ignoredA) { }
                        if (nmA == null || badNames.contains(nmA)) continue;
                        boolean inSkip = false;
                        for (String sk : skipped) if (sk.equals(nmA)) inSkip = true;
                        if (inSkip) continue;
                        sb.append("\"").append(nmA.replace("\"", "'")).append("\",\"能装\",\"\"\n");
                    }
                    String fn = "批量预检_" + stamp().replace("-", "").replace(" ", "_").replace(":", "") + ".csv";
                    if (savedTree() == null) {
                        toast("先授权保存目录才能导出（签名 APK → 存到 下载/码仓/私钥）");
                        return;
                    }
                    String where = saveTextToFixed(fn, "text/csv", sb.toString());
                    toast("✅ 预检清单已导出");
                    shell("预检清单已导出", "文件位置：下载 / " + where
                            + "\n\n一共 " + all.size() + " 个包，" + conflicts.size() + " 个判为装不上。"
                            + "\n想核对哪个为什么装不上，用 WPS/Excel 打开这一份就行。", null, "知道了", 0, null, null).show();
                } catch (final Throwable e) {
                    errDialog("导出失败", String.valueOf(e.getMessage()));
                }
            }
        });
        box.addView(exp);

        TextView cancel = linkBtn("取消，回去调整勾选", new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        box.addView(cancel);

        int width = (int) (getResources().getDisplayMetrics().widthPixels - dp(40));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0xAA000000);
        wrap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER);
        wrap.addView(box, clp);
        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.setLayout(MATCH, MATCH);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.show();
    }

    /** v3.8.14：不依赖系统选择器多选，直接在已授权目录里勾 */
    void showBatchPicker() {
        if (savedTree() == null) {
            toast("批量签名先授权保存目录：点「存到 下载/码仓/私钥」");
            return;
        }
        final java.util.List<ApkItem> items = new java.util.ArrayList<ApkItem>();
        try {
            Uri tree = Uri.parse(savedTree());
            String tid = android.provider.DocumentsContract.getTreeDocumentId(tree);
            Uri root = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, tid);
            Uri d1 = SUB1.equals(docName(root)) ? root : childDir(root, SUB1);
            scanApks(d1, items, 0);
        } catch (Throwable t) {
            errDialog("读不到保存目录", String.valueOf(t.getMessage()));
            return;
        }
        if (items.isEmpty()) {
            shell("保存目录里还没 APK",
                    "把要签的包放进「下载/码仓」（子目录也会扫），再点「批量签名」。",
                    null, "📂 打开目录", 0, new Act() {
                        @Override public void run() { openSavedDir(); }
                    }, "知道了").show();
            return;
        }

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(16));
        box.setBackground(bg(C_CARD2, dp(18), C_BORDER, dp(1)));
        TextView ttl = tv("批量签名 · 勾选要签的包", 15, C_TEXT);
        ttl.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(ttl);
        TextView hint = tv("扫到 " + items.size() + " 个 APK，来自「下载/码仓」及两层子目录。勾完点「开始签名」，同名产物直接覆盖。",
                11, C_MUTED);
        hint.setPadding(0, dp(8), 0, 0);
        hint.setLineSpacing(dp(3), 1f);
        box.addView(hint);

        // v3.8.18：实时显示「已选 N / 总数」，勾多勾少心里有数
        int selInit = 0;
        for (int i = 0; i < items.size(); i++) if (batchPickMemo.contains(items.get(i).name)) selInit++;
        final TextView cntLine = tv("已选 " + selInit + " / " + items.size() + (selInit > 0 ? "（沿用上次勾选）" : ""),
                11, selInit > 0 ? C_GREEN_LT : C_MUTED);
        cntLine.setPadding(0, dp(6), 0, 0);
        box.addView(cntLine);

        // v3.8.21：本进程内记住上次勾了哪些（按文件名），重开不必从头再勾
        final boolean[] sel = new boolean[items.size()];
        for (int i = 0; i < items.size(); i++) sel[i] = batchPickMemo.contains(items.get(i).name);
        final TextView[] rows = new TextView[items.size()];
        LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, dp(10), 0, 0);
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            final TextView row = tv(batchRowText(items.get(i), sel[i]), 13, sel[i] ? C_GREEN_LT : C_TEXT);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setLineSpacing(dp(5), 1f);
            row.setBackground(bg(C_CARD, dp(10), C_BORDER, dp(1)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.bottomMargin = dp(8);
            if (sel[i]) row.setBackground(bg(0x1F3FBF6F, dp(10), C_GREEN, dp(1)));
            listBox.addView(row, lp);
            rows[i] = row;
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    sel[idx] = !sel[idx];
                    if (sel[idx]) batchPickMemo.add(items.get(idx).name);
                    else batchPickMemo.remove(items.get(idx).name);
                    row.setText(batchRowText(items.get(idx), sel[idx]));
                    row.setTextColor(sel[idx] ? C_GREEN_LT : C_TEXT);
                    row.setBackground(sel[idx]
                            ? bg(0x1F3FBF6F, dp(10), C_GREEN, dp(1))
                            : bg(C_CARD, dp(10), C_BORDER, dp(1)));
                    int n = 0;
                    for (boolean b : sel) if (b) n++;
                    cntLine.setText("已选 " + n + " / " + items.size());
                    cntLine.setTextColor(n > 0 ? C_GREEN_LT : C_MUTED);
                }
            });
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(listBox, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(MATCH, dp(330));
        svlp.topMargin = dp(4);
        box.addView(sv, svlp);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dp(14), 0, 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        // v3.8.18：一个按钮两用——没全选就全选，已全选再点一次全部取消
        final TextView allBtn = pill("全选", false, null);
        allBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean allOn = true;
                for (boolean b : sel) if (!b) { allOn = false; break; }
                if (allOn) {
                    for (int i = 0; i < sel.length; i++) if (sel[i]) rows[i].performClick();
                } else {
                    for (int i = 0; i < sel.length; i++) if (!sel[i]) rows[i].performClick();
                }
            }
        });
        btns.addView(allBtn, blp);
        btns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(44)));
        TextView goBtn = pill("开始签名", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                java.util.List<Uri> pick = new java.util.ArrayList<Uri>();
                for (int i = 0; i < sel.length; i++) if (sel[i]) pick.add(items.get(i).uri);
                if (pick.isEmpty()) { toast("先勾至少一个包"); return; }
                d.dismiss();
                // v3.8.19：先进预检，再决定签哪些
                startBatch(pick);
            }
        });
        btns.addView(goBtn, blp);
        btns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(44)));
        TextView cancelBtn = pill("取消", false, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        btns.addView(cancelBtn, blp);
        box.addView(btns);

        TextView alt = linkBtn("改用系统文件选择器多选（部分机型不支持）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                startPickSignSrcMulti();
            }
        });
        box.addView(alt);

        int width = (int) (getResources().getDisplayMetrics().widthPixels - dp(40));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0xAA000000);
        wrap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER);
        wrap.addView(box, clp);
        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.setLayout(MATCH, MATCH);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.show();
    }

    /** v3.8.14：把文本按固定目录写盘（导出清单用） */
    String saveTextToFixed(String fn, String mime, String text) throws Exception {
        String t = savedTree();
        if (t == null) throw new IllegalStateException("还没授权保存目录");
        Uri tree = Uri.parse(t);
        String docId = android.provider.DocumentsContract.getTreeDocumentId(tree);
        Uri root = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        String treeName = docName(root);
        Uri d1 = SUB1.equals(treeName) ? root : childDir(root, SUB1);
        Uri d2 = childDir(d1, SUB2);
        Uri existing = childFile(d2, fn);
        Uri target = existing != null ? existing
                : android.provider.DocumentsContract.createDocument(getContentResolver(), d2, mime, fn);
        java.io.OutputStream os = getContentResolver().openOutputStream(target, "wt");
        try {
            os.write(("\uFEFF" + text).getBytes("UTF-8"));
            os.flush();
        } finally {
            os.close();
        }
        return SUB1 + "/" + SUB2 + "/" + fn;
    }

    // ================= v3.8.13：一条龙收尾 / 批量 / 记录 =================

    /** v3.8.13②：装好后直接把人送进目标 App */
    void openInstalledApp(String pkg) {
        if (pkg == null) return;
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) { toast("这个包没有可启动的界面"); return; }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            errDialog("打不开", String.valueOf(t.getMessage()));
        }
    }

    /** v3.8.13⑤：批量签名入口 */
    void startPickSignSrcMulti() {
        if (savedTree() == null) { toast("批量签名要先授权保存目录：点「存到 下载/码仓/私钥」"); return; }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, REQ_SIGN_SRC_MULTI); }
        catch (Throwable t) { errDialog("无法打开文件选择器", String.valueOf(t.getMessage())); }
    }

    void onBatchPicked(android.content.ClipData cd) {
        java.util.List<Uri> uris = new java.util.ArrayList<Uri>();
        for (int k = 0; k < cd.getItemCount(); k++) {
            android.content.ClipData.Item it = cd.getItemAt(k);
            if (it != null && it.getUri() != null) uris.add(it.getUri());
        }
        if (uris.isEmpty()) { toast("没有选中文件"); return; }
        startBatch(uris);
    }

    /** v3.8.14：把一批 Uri 依次签完并覆盖写到 下载/码仓/私钥 */
    void signBatch(final java.util.List<Uri> uris) {
        if (uris == null || uris.isEmpty()) { toast("没有要签的包"); return; }
        byte[] ks;
        String pass;
        String typed = fSignPw == null ? "" : fSignPw.getText().toString().trim();
        if (signKeySource == null) {
            if (!vault.hasKeystore()) { errDialog("本机没有密钥", "先到「生成新密钥」生成一把，或导入 keystore。"); return; }
            ks = vault.readKeystore();
            pass = typed.length() > 0 ? typed : vault.password();
        } else {
            String[] kp = vault.readKeystoreEntry(signKeySource);
            if (kp == null) { errDialog("条目已失效", "保险箱里找不到这条密钥库，请重新选择。"); return; }
            ks = Base64.decode(kp[0], Base64.NO_WRAP);
            pass = typed.length() > 0 ? typed : kp[1];
        }
        if (pass == null || pass.length() == 0) { errDialog("需要口令", "请手动输入这把私钥的口令。"); return; }

        final byte[] ksBytes = ks;
        final String passWord = pass;
        final String aliasHint = signKeySource == null ? vault.alias() : null;
        final Dialog busy = busyDialog("正在批量签名 " + uris.size() + " 个…");
        busy.show();

        new Thread(new Runnable() {
            @Override public void run() {
                final StringBuilder okSb = new StringBuilder();
                final StringBuilder badSb = new StringBuilder();
                // v3.8.23：批量签成功的源包也进「最近签过的源包」快捷条
                final java.util.List<String> okSrcNames = new java.util.ArrayList<String>();
                int nok = 0;
                try {
                    X509Gen.Result r = X509Gen.inspect(ksBytes, passWord, aliasHint);
                    for (Uri u : uris) {
                        String nm = "?";
                        try {
                            nm = safeName(displayNameOf(u));
                            byte[] src = readAll(u);
                            if (src == null) throw new IllegalStateException("读出来是空的（目录授权可能只读到了元数据）");
                            if (src.length < 1024 || !(src[0] == 'P' && src[1] == 'K'))
                                throw new IllegalArgumentException("不是 APK/ZIP 结构");
                            ApkMeta pm = metaOf(src);
                            if (pm == null || pm.err != null) throw new IllegalArgumentException("读不出包信息，不是标准 APK");
                            byte[] out = ApkSigner.sign(src, r.privateKey, r.certificate);
                            String fn = outNameFor(nm);
                            saveBytesToFixed(fn, out);
                            okSb.append("✅ ").append(nm).append("  →  ").append(fn).append("\n");
                            nok++;
                            okSrcNames.add(nm);
                            try {
                                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                                byte[] d = md.digest(out);
                                StringBuilder hx = new StringBuilder();
                                for (byte b : d) hx.append(String.format("%02x", b));
                                addReleaseRecord(r.fingerprintSha256(), nm, out.length, hx.toString(), "");
                                addSignLog(signKeySource == null ? "本机当前密钥" : "保险箱·" + signKeySource,
                                        pm.pkg, fn);
                                prefs().edit().putString("keyOf:" + pm.pkg,
                                        signKeySource == null ? "__local__" : signKeySource).apply();
                            } catch (Exception ignored) { }
                        } catch (Throwable e) {
                            badSb.append("✗ ").append(nm).append("：").append(diagOf(e)).append("\n");
                            addSignLog(signKeySource == null ? "本机当前密钥" : "保险箱·" + signKeySource,
                                    nm, "-", false, diagOf(e));
                        }
                    }
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            busy.dismiss();
                            addSignLog(signKeySource == null ? "本机当前密钥" : "保险箱·" + signKeySource,
                                    "-", "-", false, diagOf(t));
                            errDialog("批量签名失败", String.valueOf(t.getMessage()));
                        }
                    });
                    return;
                }
                final int total = uris.size();
                final int okN = nok;
                final String detail = okSb.toString() + (badSb.length() > 0 ? "\n" + badSb.toString() : "");
                ui.post(new Runnable() {
                    @Override public void run() {
                        busy.dismiss();
                        saveTreeBroken = false;
                        for (int ri = okSrcNames.size() - 1; ri >= 0; ri--) pushRecentSrc(okSrcNames.get(ri));
                        // v3.8.18：批量里的产物同样要回填「同一份已装」判定
                        syncInstalledPill();
                        render(PAGE_SIGN);
                        showBatchDone(okN, total, detail);
                        toast(okN + " 个包已落到 下载/码仓/私钥");
                    }
                });
            }
        }).start();
    }

    /** v3.8.20：批量完成弹窗——结果可复制，产物目录一键打开 */
    void showBatchDone(int okN, final int total, final String detail) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(16));
        box.setBackground(bg(C_CARD2, dp(18), C_BORDER, dp(1)));
        TextView ttl = tv("批量签名完成：成功 " + okN + " / " + total, 15, okN == total ? C_GREEN_LT : C_AMBER);
        ttl.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(ttl);
        ScrollView sc = new ScrollView(this);
        TextView body = tv(detail, 11, C_MUTED);
        body.setPadding(0, dp(8), 0, 0);
        body.setLineSpacing(dp(3), 1f);
        sc.addView(body);
        box.addView(sc, new LinearLayout.LayoutParams(MATCH, dp(220)));
        TextView where = tv("产物都在  /sdcard/Download/码仓/私钥/", 11, C_MUTED);
        where.setPadding(0, dp(8), 0, 0);
        box.addView(where);
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dp(14), 0, 0);
        TextView openDir = pill("📂 打开产物目录", true, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); openSavedDir(); }
        });
        openDir.setTextSize(12);
        btns.addView(openDir, new LinearLayout.LayoutParams(0, dp(44), 1f));
        btns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(44)));
        TextView cp = pill("📋 复制结果", false, new View.OnClickListener() {
            @Override public void onClick(View v) { copyText(detail); }
        });
        cp.setTextSize(12);
        btns.addView(cp, new LinearLayout.LayoutParams(0, dp(44), 1f));
        box.addView(btns);
        // v3.8.24：签完立刻能装——直接抓目录里最新的那个产物，省得再去翻记录页
        TextView installNew = linkBtn("📲 装刚签好的那个包", new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                final java.util.List<String[]> outs = listOutFiles();
                String newest = null;
                long bestMt = -1;
                for (String[] o : outs) {
                    if (!o[0].toLowerCase(Locale.US).endsWith(".apk")) continue;
                    long mt = 0;
                    try { mt = Long.parseLong(o[2]); } catch (Throwable ignoredMt) { }
                    if (mt > bestMt) { bestMt = mt; newest = o[0]; }
                }
                if (newest == null) {
                    // 目录不给修改时间时，退一步用签名记录里最新那条的产物名
                    String rec = vault.meta("releases", "");
                    if (rec.length() > 0) {
                        String[] rf = rec.split("\n", 2)[0].split("\\|", 6);
                        if (rf.length > 1) {
                            String cand = outNameFor(rf[1]);
                            for (String[] o : outs) if (o[0].equalsIgnoreCase(cand)) { newest = o[0]; break; }
                        }
                    }
                }
                if (newest == null) { toast("产物目录里还没扫到 APK，点「📂 打开产物目录」看看"); return; }
                installOutFile(newest);
            }
        });
        installNew.setPadding(0, dp(10), 0, 0);
        box.addView(installNew);
        TextView close = linkBtn("知道了", new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        box.addView(close);
        int width = (int) (getResources().getDisplayMetrics().widthPixels - dp(40));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0xAA000000);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER);
        wrap.addView(box, clp);
        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.setLayout(MATCH, MATCH);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.show();
    }

    /** v3.8.15：报错带类型与首个栈帧，别再出现「只有一句话看不懂」 */
    String diagOf(Throwable e) {
        if (e == null) return "未知错误";
        String where = "";
        try {
            StackTraceElement[] st = e.getStackTrace();
            if (st != null && st.length > 0 && st[0] != null) {
                where = "（" + st[0].getFileName() + ":" + st[0].getLineNumber() + "）";
            }
        } catch (Throwable ignored) { }
        String m = e.getMessage();
        return (m == null || m.length() == 0 ? e.getClass().getSimpleName() : m) + where;
    }

    long tsOf(String line) {
        try { String[] f = line.split("\\|", 6); return Long.parseLong(f[4]); } catch (Throwable t) { return 0; }
    }

    /** v3.8.20：日志带年份，跨年也能分清 */
    String timeFull(long ts) {
        if (ts <= 0) return "";
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
            return f.format(new java.util.Date(ts));
        } catch (Throwable t) { return ""; }
    }

    /** v3.8.21：导出文件名时间戳 yyyyMMdd_HHmm */
    String stamp() {
        try { return new java.text.SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new java.util.Date()); }
        catch (Throwable t) { return String.valueOf(System.currentTimeMillis()); }
    }

    String timeText(long ts) {
        if (ts <= 0) return "";
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MM-dd HH:mm", Locale.US);
            return f.format(new java.util.Date(ts));
        } catch (Throwable t) { return ""; }
    }

    void deleteReleaseRow(String target) {
        String all = vault.meta("releases", "");
        StringBuilder sb = new StringBuilder();
        for (String l : all.split("\n")) {
            if (l.length() == 0 || l.equals(target)) continue;
            if (sb.length() > 0) sb.append("\n");
            sb.append(l);
        }
        vault.putMeta("releases", sb.toString());
    }

    /** v3.8.24：签名记录多选——勾几条一起删，删掉的整批可恢复 */
    void showRecordPicker(final java.util.List<String> allRows) {
        if (allRows.isEmpty()) { toast("没有记录可选"); return; }
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(16));
        box.setBackground(bg(C_CARD2, dp(18), C_BORDER, dp(1)));
        TextView ttl = tv("多选删除签名记录", 15, C_TEXT);
        ttl.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(ttl);
        TextView hint = tv("只删本机记录，已落盘的 APK 不动。删完这一页顶部可「恢复全部记录」。", 11, C_MUTED);
        hint.setPadding(0, dp(6), 0, 0);
        hint.setLineSpacing(dp(2), 1f);
        box.addView(hint);

        final int cap = Math.min(allRows.size(), 60);
        final boolean[] sel = new boolean[cap];
        final TextView cnt = tv("已选 0 / " + cap, 11, C_MUTED);
        cnt.setPadding(0, dp(8), 0, 0);
        box.addView(cnt);
        // v3.8.25：条数一多手点太慢，给「全选 / 反选 / 清空勾选」
        LinearLayout qbar = new LinearLayout(this);
        qbar.setOrientation(LinearLayout.HORIZONTAL);
        qbar.setPadding(0, dp(6), 0, 0);
        box.addView(qbar);
        final TextView[] rowViews = new TextView[cap];
        final String[] label = new String[cap];
        final Runnable syncCnt = new Runnable() {
            @Override public void run() {
                int n2 = 0;
                for (boolean b : sel) if (b) n2++;
                cnt.setText("已选 " + n2 + " / " + cap);
                cnt.setTextColor(n2 > 0 ? C_GREEN_LT : C_MUTED);
            }
        };
        final Runnable paint = new Runnable() {
            @Override public void run() {
                for (int i2 = 0; i2 < cap; i2++) {
                    if (rowViews[i2] == null) continue;
                    rowViews[i2].setText((sel[i2] ? "☑ " : "☐ ") + label[i2].substring(2));
                    rowViews[i2].setTextColor(sel[i2] ? C_GREEN_LT : C_MUTED);
                }
                syncCnt.run();
            }
        };
        TextView allBtn = linkBtn("全选", new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (int i2 = 0; i2 < cap; i2++) sel[i2] = true;
                paint.run();
            }
        });
        allBtn.setTextSize(11);
        qbar.addView(allBtn, new LinearLayout.LayoutParams(0, dp(34), 1f));
        TextView invBtn = linkBtn("反选", new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (int i2 = 0; i2 < cap; i2++) sel[i2] = !sel[i2];
                paint.run();
            }
        });
        invBtn.setTextSize(11);
        qbar.addView(invBtn, new LinearLayout.LayoutParams(0, dp(34), 1f));
        TextView noneBtn = linkBtn("清空勾选", new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (int i2 = 0; i2 < cap; i2++) sel[i2] = false;
                paint.run();
            }
        });
        noneBtn.setTextSize(11);
        qbar.addView(noneBtn, new LinearLayout.LayoutParams(0, dp(34), 1f));
        for (int i = 0; i < cap; i++) {
            String[] f = allRows.get(i).split("\\|", 6);
            String nm = f.length > 1 ? f[1] : "?";
            long ts = tsOf(allRows.get(i));
            label[i] = "☐ " + nm + "\n     " + timeText(ts);
        }
        LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < cap; i++) {
            final int idx = i;
            TextView r = tv(label[i], 11, C_MUTED);
            r.setPadding(dp(10), dp(10), dp(10), dp(10));
            r.setLineSpacing(dp(2), 1f);
            r.setBackground(bg(C_CARD, dp(10), C_BORDER, dp(1)));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rlp.topMargin = dp(6);
            r.setLayoutParams(rlp);
            r.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    sel[idx] = !sel[idx];
                    rowViews[idx].setText((sel[idx] ? "☑ " : "☐ ") + label[idx].substring(2));
                    rowViews[idx].setTextColor(sel[idx] ? C_GREEN_LT : C_MUTED);
                    syncCnt.run();
                }
            });
            rowViews[i] = r;
            listBox.addView(r, rlp);
        }
        ScrollView sc = new ScrollView(this);
        sc.addView(listBox);
        box.addView(sc, new LinearLayout.LayoutParams(MATCH, dp(360)));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dp(12), 0, 0);
        TextView cancel = pill("取消", false, new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        cancel.setTextSize(12);
        btns.addView(cancel, new LinearLayout.LayoutParams(0, dp(44), 1f));
        btns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(44)));
       // v3.8.28：勾完直接连着装，不用一条条点「装这个包」
        TextView doInst = pill("📲 装选中的", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                java.util.List<String> outs = new java.util.ArrayList<String>();
                for (int i = 0; i < cap; i++) {
                    if (!sel[i]) continue;
                    String[] f2 = allRows.get(i).split("\\|", 6);
                    if (f2.length > 1) outs.add(outNameFor(f2[1]));
                }
                if (outs.isEmpty()) { toast("一个都没勾"); return; }
                d.dismiss();
                startInstallQueue(outs, outs.size());
            }
        });
        doInst.setTextSize(12);
        LinearLayout btns2 = new LinearLayout(this);
        btns2.setOrientation(LinearLayout.HORIZONTAL);
        btns2.setPadding(0, dp(8), 0, 0);
        btns2.addView(doInst, new LinearLayout.LayoutParams(0, dp(42), 1f));
        box.addView(btns2);
        TextView doDel = pill("删除选中的", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                int n = 0;
                java.util.Set<String> drop = new java.util.HashSet<String>();
                for (int i = 0; i < cap; i++) if (sel[i]) { drop.add(allRows.get(i)); n++; }
                if (n == 0) { toast("一个都没勾"); return; }
                d.dismiss();
                final int nn = n;
                final java.util.Set<String> keep = drop;
                shell("删除 " + nn + " 条记录？", "只删本机记录，不删文件。删完可在记录页顶部一键恢复。",
                        null, "删除", 0, new Act() {
                            @Override public void run() {
                                StringBuilder kept = new StringBuilder();
                                for (String l : allRows) {
                                    if (keep.contains(l)) continue;
                                    if (kept.length() > 0) kept.append("\n");
                                    kept.append(l);
                                }
                                undoWipe = vault.meta("releases", "");
                                vault.putMeta("releases", kept.toString());
                                toast("已删除 " + nn + " 条（本页顶部可恢复）");
                                render(PAGE_HISTORY);
                            }
                        }, "取消").show();
            }
        });
        doDel.setTextSize(12);
        btns.addView(doDel, new LinearLayout.LayoutParams(0, dp(44), 1f));
        box.addView(btns);

        int width = (int) (getResources().getDisplayMetrics().widthPixels - dp(40));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0xAA000000);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(width, WRAP);
        wlp.gravity = Gravity.CENTER;
        wrap.addView(box, wlp);
        d.setContentView(wrap, new android.view.ViewGroup.LayoutParams(MATCH, MATCH));
        try {
            android.view.Window w = d.getWindow();
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF000000));
            w.setLayout(MATCH, MATCH);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        } catch (Throwable ignored) { }
        d.show();
    }

    /** v3.8.13④：签名记录页 */
    LinearLayout buildHistoryPage() {
        LinearLayout p = pageBox();
        p.addView(tv("记录只存本机：文件名、大小、SHA-256 与时间；点一条看详情，可删记录（不删文件）。", 11, C_MUTED));
        // v3.8.22：刚删掉的一条，本页顶部给一次撤销机会
        if (undoRow != null) {
            String un = "";
            String[] uf = undoRow.split("\\|", 6);
            if (uf.length > 1) un = uf[1];
            LinearLayout uc = card();
            uc.setBackground(bg(0xFF1B1512, dp(16), 0xFF6B4A1F, dp(1)));
            TextView ut = tv("已删除记录：" + un, 12, C_AMBER);
            uc.addView(ut);
            TextView uh = tv("记录删了，文件没动。若删错了点下面撤销。", 11, C_MUTED);
            uh.setPadding(0, dp(4), 0, 0);
            uc.addView(uh);
            LinearLayout ub = new LinearLayout(this);
            ub.setOrientation(LinearLayout.HORIZONTAL);
            ub.setPadding(0, dp(8), 0, 0);
            TextView uBack = pill("↩ 撤销删除", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String cur = vault.meta("releases", "");
                    String row = undoRow;
                    undoRow = null;
                    vault.putMeta("releases", row + (cur.length() > 0 ? "\n" + cur : ""));
                    toast("记录已恢复");
                    render(PAGE_HISTORY);
                }
            });
            ub.addView(uBack, new LinearLayout.LayoutParams(0, dp(40), 1f));
            ub.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
            TextView uDrop = pill("不用了", true, new View.OnClickListener() {
                @Override public void onClick(View v) { undoRow = null; render(PAGE_HISTORY); }
            });
            ub.addView(uDrop, new LinearLayout.LayoutParams(0, dp(40), 1f));
            uc.addView(ub);
            p.addView(uc, cardLp());
        }
        // v3.8.23：清空全部记录后的一次性恢复入口
        if (undoWipe != null && undoWipe.trim().length() > 0) {
            int wn = 0;
            for (String wl : undoWipe.split("\n")) if (wl.trim().length() > 0) wn++;
            LinearLayout wc = card();
            wc.setBackground(bg(0xFF1B1512, dp(16), 0xFF6B4A1F, dp(1)));
            wc.addView(tv("已清空 " + wn + " 条签名记录", 12, C_AMBER));
            TextView wh = tv("清空前已自动导出备份 CSV（没授权目录时除外）。点下面可把记录整批写回。", 11, C_MUTED);
            wh.setPadding(0, dp(4), 0, 0);
            wh.setLineSpacing(dp(2), 1f);
            wc.addView(wh);
            LinearLayout wb = new LinearLayout(this);
            wb.setOrientation(LinearLayout.HORIZONTAL);
            wb.setPadding(0, dp(8), 0, 0);
            TextView wBack = pill("↩ 恢复全部记录", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String row = undoWipe;
                    undoWipe = null;
                    vault.putMeta("releases", row);
                    toast("记录已恢复");
                    render(PAGE_HISTORY);
                }
            });
            wb.addView(wBack, new LinearLayout.LayoutParams(0, dp(40), 1f));
            wb.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
            TextView wDrop = pill("不用了", true, new View.OnClickListener() {
                @Override public void onClick(View v) { undoWipe = null; render(PAGE_HISTORY); }
            });
            wb.addView(wDrop, new LinearLayout.LayoutParams(0, dp(40), 1f));
            wc.addView(wb);
            p.addView(wc, cardLp());
        }
        String all = vault.meta("releases", "");
        final java.util.List<String> allLines = new java.util.ArrayList<String>();
        for (String l : all.split("\n")) if (l.trim().length() > 0) allLines.add(l);
        if (allLines.isEmpty()) {
            // v3.8.27：空态别只留一句「还没有记录」，把三个下一步直接摆出来
            LinearLayout c = card();
            TextView t0 = tv("还没有签名记录", 14, C_TEXT);
            t0.setTypeface(Typeface.DEFAULT_BOLD);
            c.addView(t0);
            TextView t1 = tv("签过任意一个 APK 之后，这里会自动留一条：时间 · 密钥 · 包名 · 产物 · 上次安装结果。"
                    + "下面三步按顺序走一遍就能签出第一个包。", 11, C_MUTED);
            t1.setPadding(0, dp(6), 0, 0);
            t1.setLineSpacing(dp(3), 1f);
            c.addView(t1);
            boolean treeOk = savedTree() != null;
            c.addView(pill(treeOk ? "① 保存目录已授权 ✓" : "① 授权保存目录 下载/码仓/私钥", !treeOk,
                    new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (savedTree() != null) { toast("已经授权过了，直接去签名就行"); return; }
                    pickSaveTree();
                }
            }), blockLp());
            c.addView(pill("② 去签名一个 APK", true, new View.OnClickListener() {
                @Override public void onClick(View v) { render(PAGE_SIGN); }
            }), blockLp());
            c.addView(pill("③ 先看看目录里现在有什么（体检 & 清理）", false, new View.OnClickListener() {
                @Override public void onClick(View v) { render(PAGE_AUDIT); }
            }), blockLp());
            p.addView(c, cardLp());
            return p;
        }
        java.util.Collections.sort(allLines, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) {
                long x = tsOf(b), y = tsOf(a);
                return x < y ? -1 : (x > y ? 1 : 0);
            }
        });

        // v3.8.19：按包名/文件名筛选——只影响本页展示与 CSV 导出的范围
        // v3.8.21：叠加时间维度（全部 / 最近 24 小时 / 最近 7 天）
        final java.util.List<String> lines = new java.util.ArrayList<String>();
        final String qf = histFilter == null ? "" : histFilter.trim().toLowerCase(Locale.US);
        final long nowMs = System.currentTimeMillis();
        final long rangeMs = histRange == 1 ? 24L * 3600 * 1000 : (histRange == 2 ? 7L * 24 * 3600 * 1000 : 0L);
        // v3.8.24：筛选同时匹配「源包名 / 产物名」，多个词用空格分隔需全部命中
        final String[] qTokens = qf.length() == 0 ? new String[0] : qf.split("\\s+");
        for (String l : allLines) {
            String[] c0 = l.split("\\|", 6);
            String nm0 = c0.length > 1 ? c0[1] : "";
            String hay0 = (nm0 + " " + outNameFor(nm0)).toLowerCase(Locale.US);
            if (qTokens.length > 0) {
                boolean allHit = true;
                for (String tk : qTokens) {
                    if (tk.length() > 0 && !hay0.contains(tk)) { allHit = false; break; }
                }
                if (!allHit) continue;
            }
            // v3.8.25：按签名密钥快捷筛
            if (histKeyFp != null && histKeyFp.length() > 0) {
                String k0 = c0.length > 0 ? c0[0] : "";
                if (!k0.startsWith(histKeyFp)) continue;
            }
            if (rangeMs > 0) {
                long t0 = tsOf(l);
                if (t0 > 0 && nowMs - t0 > rangeMs) continue;
            }
            // v3.8.30：按安装状态筛（已装上 / 没装上 / 没装过）
            if (histInst != null && histInst.length() > 0) {
                int st0 = installStatusOf(outNameFor(nm0));
                if ("ok".equals(histInst) && st0 != 1) continue;
                if ("fail".equals(histInst) && st0 != 2) continue;
                if ("none".equals(histInst) && st0 != 0) continue;
            }
            lines.add(l);
        }

        // v3.8.32：按所选排序收敛展示顺序（导出也吃这个顺序）
        if (histSort >= 1) {
            java.util.Collections.sort(lines, new java.util.Comparator<String>() {
                @Override public int compare(String a1, String b1) {
                    // v3.8.34：按钥匙指纹
                    if (histSort == 4) {
                        String ka = a1.split("\\|", 6)[0], kb = b1.split("\\|", 6)[0];
                        int cmpk = ka.compareToIgnoreCase(kb);
                        if (cmpk != 0) return histSortAsc ? cmpk : -cmpk;
                        return tsOf(a1) == tsOf(b1) ? 0 : (tsOf(a1) < tsOf(b1) ? 1 : -1);
                    }
                    // v3.8.33：按包名（源包名）字母序，同名再按时间新→旧
                    if (histSort == 3) {
                        String pa = a1.split("\\|", 6)[1], pb = b1.split("\\|", 6)[1];
                        int cmp = pa.compareToIgnoreCase(pb);
                        if (cmp != 0) return histSortAsc ? cmp : -cmp;
                        return tsOf(a1) == tsOf(b1) ? 0 : (tsOf(a1) < tsOf(b1) ? 1 : -1);
                    }
                    if (histSort == 1) {
                        long sa = 0, sb = 0;
                        try { sa = Long.parseLong(a1.split("\\|", 6)[2]); } catch (Throwable ignored1) { }
                        try { sb = Long.parseLong(b1.split("\\|", 6)[2]); } catch (Throwable ignored2) { }
                        int d1 = sa == sb ? 0 : (sa < sb ? 1 : -1);
                        return histSortAsc ? -d1 : d1;
                    }
                    int sla = installStatusOf(outNameFor(a1.split("\\|", 6)[1]));
                    int slb = installStatusOf(outNameFor(b1.split("\\|", 6)[1]));
                    int ra = sla == 2 ? 0 : (sla == 1 ? 1 : 2);   // 没装上排最前
                    int rb = slb == 2 ? 0 : (slb == 1 ? 1 : 2);
                    if (ra != rb) return histSortAsc ? (ra < rb ? 1 : -1) : (ra < rb ? -1 : 1);
                    return tsOf(a1) == tsOf(b1) ? 0 : (tsOf(a1) < tsOf(b1) ? 1 : -1);
                }
            });
        }

        // v3.8.21：时间维度快捷段
        LinearLayout rbar = new LinearLayout(this);
        rbar.setOrientation(LinearLayout.HORIZONTAL);
        rbar.setPadding(0, dp(8), 0, 0);
        final String[] rNames = {"全部时间", "最近 24 小时", "最近 7 天"};
        for (int ri = 0; ri < 3; ri++) {
            final int rIdx = ri;
            TextView rb = pill(rNames[ri], histRange == ri, new View.OnClickListener() {
                @Override public void onClick(View v) { histRange = rIdx; render(PAGE_HISTORY); }
            });
            rb.setTextSize(11);
            rbar.addView(rb, new LinearLayout.LayoutParams(0, dp(38), 1f));
            if (ri < 2) rbar.addView(new View(this), new LinearLayout.LayoutParams(dp(6), dp(38)));
        }
        p.addView(rbar);

        LinearLayout filterBar = card();
        // v3.8.25：多把钥匙混用时按钥匙筛——先从全量记录里收集出现的密钥（最多 3 个）
        java.util.LinkedHashMap<String, Integer> keyCnt = new java.util.LinkedHashMap<String, Integer>();
        for (String kl : allLines) {
            String[] kf2 = kl.split("\\|", 6);
            String kk = kf2.length > 0 ? kf2[0] : "";
            if (kk.length() < 8) continue;
            Integer cntK = keyCnt.get(kk);
            keyCnt.put(kk, cntK == null ? 1 : cntK + 1);
        }
        if (keyCnt.size() > 1) {
            LinearLayout kbar = new LinearLayout(this);
            kbar.setOrientation(LinearLayout.HORIZONTAL);
            kbar.setPadding(0, dp(8), 0, 0);
            int allCnt = allLines.size();
            TextView allK = pill("🔑 全部（" + allCnt + "）", histKeyFp == null || histKeyFp.length() == 0, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    histKeyFp = "";
                    prefs().edit().putString("histKeyFp", "").apply();
                    render(PAGE_HISTORY);
                }
            });
            allK.setTextSize(11);
            kbar.addView(allK, new LinearLayout.LayoutParams(0, dp(36), 1f));
            int shown = 0;
            for (final String kk : keyCnt.keySet()) {
                if (shown >= 2) break;
                String fp = kk.substring(0, 2) + ":" + kk.substring(2, 4) + ":" + kk.substring(4, 6) + ":" + kk.substring(6, 8);
                Integer ckN = keyCnt.get(kk);
                TextView kp = pill("🔑 " + fp + "（" + (ckN == null ? 0 : ckN) + "）", kk.equals(histKeyFp), new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        histKeyFp = kk;
                        prefs().edit().putString("histKeyFp", kk).apply();
                        render(PAGE_HISTORY);
                    }
                });
                kp.setTextSize(11);
                kbar.addView(new View(this), new LinearLayout.LayoutParams(dp(6), dp(36)));
                kbar.addView(kp, new LinearLayout.LayoutParams(0, dp(36), 1f));
                shown++;
            }
            filterBar.addView(kbar);
        }
        final EditText fFilter = input("按包名或产物名筛选（如 macang、signed；多个词用空格）", histFilter == null ? "" : histFilter);
        // v3.8.20：键盘上直接按搜索即筛选，不用再挪手指去点按钮
        fFilter.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        fFilter.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                histFilter = v.getText().toString().trim();
                prefs().edit().putString("histFilter", histFilter).apply();
                render(PAGE_HISTORY);
                return true;
            }
        });
        filterBar.addView(fFilter);
        LinearLayout fbtns = new LinearLayout(this);
        fbtns.setOrientation(LinearLayout.HORIZONTAL);
        fbtns.setPadding(0, dp(8), 0, 0);
        TextView fGo = pill("筛选", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                histFilter = fFilter.getText().toString().trim();
                prefs().edit().putString("histFilter", histFilter).apply();
                render(PAGE_HISTORY);
            }
        });
        fbtns.addView(fGo, new LinearLayout.LayoutParams(0, dp(40), 1f));
        fbtns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
        TextView fClr = pill("清除", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                histFilter = "";
                prefs().edit().remove("histFilter").apply();
                fFilter.setText("");
                render(PAGE_HISTORY);
            }
        });
        fbtns.addView(fClr, new LinearLayout.LayoutParams(0, dp(40), 1f));
        filterBar.addView(fbtns);
        // v3.8.30：安装状态快捷筛——哪几个一直装不上去，一眼筛出来
        LinearLayout ibar = new LinearLayout(this);
        ibar.setOrientation(LinearLayout.HORIZONTAL);
        ibar.setPadding(0, dp(6), 0, 0);
        final String[] iKeys = {"", "ok", "fail", "none"};
        final String[] iNames = {"全部状态", "已装上", "没装上", "没装过"};
        for (int ii = 0; ii < 4; ii++) {
            final String ik = iKeys[ii];
            boolean on = (histInst == null ? "" : histInst).equals(ik);
            TextView ip = pill(iNames[ii], on, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    histInst = ik;
                    prefs().edit().putString("histInst", ik).apply();
                    render(PAGE_HISTORY);
                }
            });
            ip.setTextSize(11);
            ibar.addView(ip, new LinearLayout.LayoutParams(0, dp(38), 1f));
            if (ii < 3) ibar.addView(new View(this), new LinearLayout.LayoutParams(dp(5), dp(38)));
        }
        filterBar.addView(ibar);
        // v3.8.32：排序方式——时间 / 体积 / 安装状态，列表与导出同一口径
        // v3.8.34：拆两行，补「按钥匙」与「升降方向」
        LinearLayout sbar2 = new LinearLayout(this);
        sbar2.setOrientation(LinearLayout.HORIZONTAL);
        sbar2.setPadding(0, dp(6), 0, 0);
        final String[] stNames = {"按时间", "按体积", "按状态"};
        for (int si2 = 0; si2 < 3; si2++) {
            final int sIdx2 = si2;
            TextView sp2 = pill(stNames[si2], histSort == si2, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    histSort = sIdx2;
                    prefs().edit().putInt("histSort", sIdx2).apply();
                    render(PAGE_HISTORY);
                }
            });
            sp2.setTextSize(11);
            sbar2.addView(sp2, new LinearLayout.LayoutParams(0, dp(38), 1f));
            if (si2 < 2) sbar2.addView(new View(this), new LinearLayout.LayoutParams(dp(4), dp(38)));
        }
        filterBar.addView(sbar2);
        LinearLayout sbar3 = new LinearLayout(this);
        sbar3.setOrientation(LinearLayout.HORIZONTAL);
        sbar3.setPadding(0, dp(4), 0, 0);
        final String[] stNames3 = {"按包名", "按钥匙"};
        for (int si3 = 0; si3 < 2; si3++) {
            final int sIdx3 = si3 + 3;
            TextView sp3 = pill(stNames3[si3], histSort == sIdx3, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    histSort = sIdx3;
                    prefs().edit().putInt("histSort", sIdx3).apply();
                    render(PAGE_HISTORY);
                }
            });
            sp3.setTextSize(11);
            sbar3.addView(sp3, new LinearLayout.LayoutParams(0, dp(38), 1f));
            sbar3.addView(new View(this), new LinearLayout.LayoutParams(dp(4), dp(38)));
        }
        TextView dirPill = pill(histSortAsc ? "↕ 升序" : "↕ 降序", histSortAsc, new View.OnClickListener() {
            @Override public void onClick(View v) {
                histSortAsc = !histSortAsc;
                prefs().edit().putBoolean("histSortAsc", histSortAsc).apply();
                render(PAGE_HISTORY);
            }
        });
        dirPill.setTextSize(11);
        sbar3.addView(dirPill, new LinearLayout.LayoutParams(0, dp(38), 1f));
        filterBar.addView(sbar3);
        p.addView(filterBar, cardLp());

        // v3.8.14：条数统计 + 一键导出清单
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, dp(8), 0, dp(6));
        boolean filtered = qf.length() > 0 || rangeMs > 0;
        TextView cnt = tv((filtered
                        ? "筛选命中 " + lines.size() + " / " + allLines.size() + " 条"
                            + (rangeMs > 0 ? " · " + rNames[histRange] : "")
                        : "共 " + lines.size() + " 条（只留最近 200）"),
                11, filtered ? C_GREEN_LT : C_MUTED);
        bar.addView(cnt, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView exp = linkBtn("导出清单 CSV", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (savedTree() == null) { toast("先授权保存目录，再导出"); return; }
                // v3.8.19：导出的就是当前筛选结果，不再永远全量
                // v3.8.32：排序会直接反映到列表与导出，导出前先说明口径
        // v3.8.31：导出「当前视图」——多带一列安装状态，且文件名标出筛选条件
                StringBuilder sb = new StringBuilder("文件名,大小(B),SHA-256,时间,保存位置,安装状态\n");
                for (String l : lines) {
                    String[] c = l.split("\\|", 6);
                    if (c.length < 5) continue;
                    // v3.8.18：原来「下载地址」列永远空着没有意义，换成真实落盘位置
                    String where = "下载/码仓/私钥/" + outNameFor(c[1]);
                    int st1 = installStatusOf(outNameFor(c[1]));
                    sb.append("\"").append(c[1].replace("\"", "'")).append("\",")
                      .append(c[2]).append(",")
                      .append(c[3]).append(",")
                      .append(timeText(tsOf(l))).append(",")
                      .append(where).append(",")
                      .append(st1 == 1 ? "已装上" : (st1 == 2 ? "没装上" : "没装过")).append("\n");
                }
                StringBuilder tagSb = new StringBuilder();
                if (qf.length() > 0) tagSb.append("_筛选");
                if (histRange > 0) tagSb.append("_").append(histRange == 1 ? "24h" : "7d");
                if (histInst != null && histInst.length() > 0) tagSb.append("_")
                        .append("ok".equals(histInst) ? "已装上" : ("fail".equals(histInst) ? "没装上" : "没装过"));
                if (histSort > 0) tagSb.append("_").append(histSort == 1 ? "按体积"
                        : (histSort == 2 ? "按状态" : (histSort == 3 ? "按包名" : "按钥匙")))
                        .append(histSortAsc ? "升" : "降");
                try {
                    String path = saveTextToFixed("签名记录视图" + tagSb + "_" + stamp() + ".csv", "text/csv", sb.toString());
                    toast("已导出：" + path);
                } catch (Throwable t) {
                    errDialog("导出失败", String.valueOf(t.getMessage()));
                }
            }
        });
        bar.addView(exp);
        p.addView(bar);

        // v3.8.22：清空全部记录——先自动导出备份 CSV，再清
        LinearLayout wipeBar = new LinearLayout(this);
        wipeBar.setOrientation(LinearLayout.HORIZONTAL);
        wipeBar.setGravity(Gravity.CENTER_VERTICAL);
        wipeBar.setPadding(0, 0, 0, dp(4));
        TextView wipeAll = linkDanger("清空全部记录", new View.OnClickListener() {
            @Override public void onClick(View v) {
                shell("清空全部签名记录？", "共 " + allLines.size() + " 条。\n"
                                + (savedTree() != null ? "清空前会先自动导出「签名记录备份_<时间>.csv」到 下载/码仓/私钥。\n" : "")
                                + "只清本机记录，已落盘的 APK 文件不动。",
                        null, "备份并清空", 0, new Act() {
                            @Override public void run() {
                                if (savedTree() != null) {
                                    StringBuilder sb = new StringBuilder("文件名,大小(B),SHA-256,时间,保存位置\n");
                                    for (String l : allLines) {
                                        String[] c = l.split("\\|", 6);
                                        if (c.length < 5) continue;
                                        sb.append("\"").append(c[1].replace("\"", "'")).append("\",")
                                          .append(c[2]).append(",").append(c[3]).append(",")
                                          .append(timeText(tsOf(l))).append(",下载/码仓/私钥/")
                                          .append(outNameFor(c[1])).append("\n");
                                    }
                                    try { saveTextToFixed("签名记录备份_" + stamp() + ".csv", "text/csv", sb.toString()); }
                                    catch (Throwable t) { errDialog("备份失败，已停止清空", String.valueOf(t.getMessage())); return; }
                                }
                                undoWipe = vault.meta("releases", "");
                                vault.putMeta("releases", "");
                                undoRow = null;
                                toast("已清空签名记录（本页顶部可恢复）");
                                render(PAGE_HISTORY);
                            }
                        }, "取消").show();
            }
        });
        wipeAll.setTextSize(11);
        wipeBar.addView(wipeAll);
        // v3.8.24：多条一起删（删前整批留在内存里，可一键恢复）
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, dp(30), 1f);
        wipeBar.addView(new View(this), spLp);
        TextView multi = linkBtn("☑ 多选删除", new View.OnClickListener() {
            @Override public void onClick(View v) { showRecordPicker(new java.util.ArrayList<String>(allLines)); }
        });
        multi.setTextSize(11);
        wipeBar.addView(multi);
        p.addView(wipeBar);

        // v3.8.23：进页时一次性扫一遍私钥目录，记着的包若已不在，行内直接标出来
        final java.util.Set<String> dirNow = new java.util.HashSet<String>();
        final boolean dirKnown = savedTree() != null;
        if (dirKnown) {
            try { for (String[] df : listOutFiles()) dirNow.add(df[0]); } catch (Throwable ignored) { }
        }
        int n = 0;
        for (final String line : lines) {
            final String[] f = line.split("\\|", 6);
            if (f.length < 5) continue;
            long sz0 = 0;
            try { sz0 = Long.parseLong(f[2]); } catch (Throwable ignored) { }
            final long size = sz0;
            final String apkSha = f[3];
            final String url = f.length > 5 ? f[5] : "";
            final String nm = f[1];
            LinearLayout c = card();

            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = tv(nm, 13, C_TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            head.addView(name, new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView tm = tv(timeText(tsOf(line)), 11, C_MUTED);
            head.addView(tm);
            c.addView(head);

            // v3.8.25：行内带上签它的那把钥匙，多把钥匙混用时一眼能分
            String kf0 = f[0] == null ? "" : f[0];
            String keyTag = kf0.length() >= 8 ? (kf0.substring(0, 2) + ":" + kf0.substring(2, 4) + ":"
                    + kf0.substring(4, 6) + ":" + kf0.substring(6, 8)) : kf0;
            TextView sub = tv(sizeText(size) + "   " + (apkSha.length() > 16 ? apkSha.substring(0, 16) + "…" : apkSha)
                    + (keyTag.length() > 0 ? "\n🔑 " + keyTag : ""), 11, C_MUTED);
            sub.setLineSpacing(dp(2), 1f);
            sub.setPadding(0, dp(6), 0, 0);
            c.addView(sub);

            // v3.8.27：这条产物的上一次安装结果（装上了 / 没装成+原因）
            String lastInst = lastInstallOf(outNameFor(nm));
            if (lastInst != null) {
                TextView li = tv(lastInst, 10, lastInst.startsWith("✅") ? C_GREEN_LT : C_AMBER);
                li.setPadding(0, dp(4), 0, 0);
                c.addView(li);
            }
            // v3.8.23：文件不在位就别等点「装这个包」才发现
            final boolean fileMissing = dirKnown && !dirNow.contains(outNameFor(nm));
            if (fileMissing) {
                TextView miss = tv("⚠ 私钥目录里已没有 " + outNameFor(nm) + "（可能被删、改名或被清理）", 11, C_AMBER);
                miss.setPadding(0, dp(6), 0, 0);
                miss.setLineSpacing(dp(2), 1f);
                c.addView(miss);
            }

            LinearLayout act = new LinearLayout(this);
            act.setOrientation(LinearLayout.HORIZONTAL);
            act.setPadding(0, dp(8), 0, 0);
            // v3.8.18：每行都开同一个目录太冗余，这里改成「复制这个包的完整路径」
            final String rowPath = "/sdcard/Download/码仓/私钥/" + outNameFor(nm);
            // v3.8.22：直接从记录里装这个包（先确认文件还在）
            // v3.8.29：按上次安装结果上色——上次装上了就绿、上次没装上就琥珀，点开先看原因
            boolean lastOk3 = lastInst != null && lastInst.startsWith("✅");
            String instLabel = lastInst == null ? "📲 装这个包"
                    : (lastOk3 ? "📲 再装一次（上次装上了）" : "📲 重装（上次没装上）");
            TextView inst = lastInst == null ? pill(instLabel, false, new View.OnClickListener() {
                @Override public void onClick(View v) { installOutFile(outNameFor(nm)); }
            }) : (lastOk3 ? pill(instLabel, true, new View.OnClickListener() {
                @Override public void onClick(View v) { installOutFile(outNameFor(nm)); }
            }) : pillAmber(instLabel, new View.OnClickListener() {
                @Override public void onClick(View v) { installOutFile(outNameFor(nm)); }
            }));
            inst.setTextSize(12);
            act.addView(inst, new LinearLayout.LayoutParams(0, dp(40), 1f));
            act.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
            // v3.8.19：从文字链接升成按钮，点起来更明确
            TextView open = pill("📋 复制完整路径", false, new View.OnClickListener() {
                @Override public void onClick(View v) { copyText(rowPath); }
            });
            open.setTextSize(12);
            act.addView(open, new LinearLayout.LayoutParams(0, dp(40), 1f));
            c.addView(act);

            LinearLayout act2 = new LinearLayout(this);
            act2.setOrientation(LinearLayout.HORIZONTAL);
            act2.setGravity(Gravity.CENTER_VERTICAL);
            act2.setPadding(0, dp(4), 0, 0);
            TextView del = linkDanger("删除记录（可撤销）", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    shell("删除这条记录？", nm + "\n只删本机记录，不删已落盘的文件。\n删错了本页顶部可「↩ 撤销删除」。", null, "删除", 0, new Act() {
                        @Override public void run() {
                            undoRow = line;
                            deleteReleaseRow(line);
                            render(PAGE_HISTORY);
                        }
                    }, "取消").show();
                }
            });
            act2.addView(del, new LinearLayout.LayoutParams(0, WRAP, 1f));
            c.addView(act2);

            c.setClickable(true);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    shell(nameOfRecord(nm), "大小  " + sizeText(size) + "\n时间  " + timeText(tsOf(line))
                                    + "\n\nSHA-256\n" + apkSha
                                    + "\n\n保存位置  " + rowPath
                                    + (url.length() > 0 ? "\n\n下载地址  " + url : ""),
                            null, "复制 SHA-256", 0, new Act() {
                                @Override public void run() { copyText(apkSha); }
                            }, "关闭").show();
                }
            });
            p.addView(c, cardLp());
            if (++n >= 60) break;
        }

        // v3.8.19：密钥使用日志——哪把密钥什么时候签了哪个包（纯本机，可导出）
        p.addView(buildSignLogCard(), cardLp());
        // v3.8.22：私钥目录体检（孤儿产物可清理）
        p.addView(buildOutAuditCard(), cardLp());
        return p;
    }

    /** v3.8.20：追加一条密钥使用日志，带成功/失败状态与原因（最多留 300 条） */
    /** v3.8.27：记一条安装回执（最多留 120 条） */
    void addInstallLog(String pkg, String outName, boolean ok, String cause) {
        try {
            String old = prefs().getString("installlog", "");
            String add = System.currentTimeMillis() + "|" + (pkg == null ? "?" : pkg) + "|"
                    + (outName == null ? "?" : outName) + "|" + (ok ? "1" : "0") + "|"
                    + (cause == null ? "" : cause.replace("|", "/").replace("\n", " "));
            String merged = add + (old.length() > 0 ? "\n" + old : "");
            String[] rows = merged.split("\n");
            StringBuilder cut = new StringBuilder();
            int keep = rows.length > 120 ? 120 : rows.length;
            for (int i = 0; i < keep; i++) {
                if (rows[i].trim().length() == 0) continue;
                if (cut.length() > 0) cut.append("\n");
                cut.append(rows[i]);
            }
            prefs().edit().putString("installlog", cut.toString()).apply();
        } catch (Throwable ignored) { }
    }

    /** v3.8.30：某份产物的安装状态 1=装上了 2=没装上 0=没装过（取最近一条回执） */
    int installStatusOf(String outName) {
        if (outName == null) return 0;
        try {
            for (String l : prefs().getString("installlog", "").split("\n")) {
                if (l.trim().length() == 0) continue;
                String[] f = l.split("\\|", 5);
                if (f.length < 4) continue;
                if (!outName.equals(f[2])) continue;
                return "1".equals(f[3]) ? 1 : 2;
            }
        } catch (Throwable ignored) { }
        return 0;
    }

    /** v3.8.27：某份产物的最近一次安装结果文案（没有则 null） */
    String lastInstallOf(String outName) {
        if (outName == null) return null;
        try {
            for (String l : prefs().getString("installlog", "").split("\n")) {
                if (l.trim().length() == 0) continue;
                String[] f = l.split("\\|", 5);
                if (f.length < 4) continue;
                if (!outName.equals(f[2])) continue;
                long ts = 0;
                try { ts = Long.parseLong(f[0]); } catch (Throwable ignored) { }
                boolean ok = "1".equals(f[3]);
                return (ok ? "✅ 上次装这个包：装上了" : "⚠ 上次装这个包没装成" + (f.length > 4 && f[4].length() > 0 ? "（" + f[4] + "）" : ""))
                        + (ts > 0 ? " · " + timeFull(ts) : "");
            }
        } catch (Throwable ignored) { }
        return null;
    }

    void addSignLog(String alias, String pkg, String outName) { addSignLog(alias, pkg, outName, true, ""); }

    void addSignLog(String alias, String pkg, String outName, boolean ok, String reason) {
        try {
            String old = prefs().getString("signlog", "");
            StringBuilder sb = new StringBuilder();
            sb.append(System.currentTimeMillis()).append("|")
              .append(alias == null ? "本机当前密钥" : alias).append("|")
              .append(pkg == null ? "?" : pkg).append("|")
              .append(outName == null ? "?" : outName).append("|")
              .append(ok ? "1" : "0").append("|")
              .append(reason == null ? "" : reason.replace("\n", " ").replace("|", "/"));
            String add = sb.toString();
            String merged = add + (old.length() > 0 ? "\n" + old : "");
            String[] rows = merged.split("\n");
            StringBuilder cut = new StringBuilder();
            int keep = rows.length > 300 ? 300 : rows.length;
            for (int i = 0; i < keep; i++) {
                if (rows[i].trim().length() == 0) continue;
                if (cut.length() > 0) cut.append("\n");
                cut.append(rows[i]);
            }
            prefs().edit().putString("signlog", cut.toString()).apply();
        } catch (Throwable ignored) { }
    }

    /** v3.8.22：私钥目录体检——哪些产物已经没有签名记录（孤儿），可一键清理 */
    /** v3.8.27：抽屉直达的目录体检页（原来得先进签名记录页往下翻） */
    LinearLayout buildAuditPage() {
        LinearLayout p = pageBox();
        p.addView(buildOutAuditCard(), cardLp());
        p.addView(buildBakCard(), cardLp());
        p.addView(tv("这里只管「下载/码仓/私钥」里的 APK 和本机记录对不对得上；"
                + "签名、删记录、看日志都在「签名记录」页。", 11, C_MUTED), cardLp());
        return p;
    }

    LinearLayout buildOutAuditCard() {
        LinearLayout c = card();
        TextView h = tv("🧹 私钥目录体检", 13, C_TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(h);
        // v3.8.24：把上次体检结论落盘，方便和这次对比（"上次 1 个孤儿，这次 0 个"）
        String lastSum = prefs().getString("auditSum", "");
        long lastAt = prefs().getLong("auditAt", 0L);
        if (lastSum.length() > 0) {
            TextView lastTv = tv("上次体检（" + timeFull(lastAt) + "）：" + lastSum, 10, C_MUTED);
            lastTv.setPadding(0, dp(4), 0, 0);
            lastTv.setLineSpacing(dp(2), 1f);
            c.addView(lastTv);
        }
        if (savedTree() == null) {
            TextView e = tv("还没授权保存目录，体检要先知道包存在哪。", 11, C_MUTED);
            e.setPadding(0, dp(6), 0, 0);
            c.addView(e);
            return c;
        }
        final java.util.List<String[]> files = listOutFiles();
        // v3.8.23：不只看名字——同名但体积对不上也算异常（产物被别的包顶掉）
        final java.util.Map<String, Long> known = new java.util.HashMap<String, Long>();
        for (String l : vault.meta("releases", "").split("\n")) {
            String[] f = l.split("\\|", 6);
            if (f.length > 1 && f[1].trim().length() > 0) {
                long rs = 0;
                try { rs = Long.parseLong(f[2]); } catch (Throwable ignored) { }
                known.put(outNameFor(f[1]), rs);
            }
        }
        int apkCount = 0;
        final java.util.List<String[]> orphans = new java.util.ArrayList<String[]>();
        final java.util.List<String[]> mismatched = new java.util.ArrayList<String[]>();
        for (String[] f : files) {
            String nm = f[0];
            if (nm == null || !nm.toLowerCase(Locale.US).endsWith(".apk")) continue;
            apkCount++;
            Long rs = known.get(nm);
            if (rs == null) {
                orphans.add(f);
            } else {
                long ds = 0;
                try { ds = Long.parseLong(f[1]); } catch (Throwable ignored) { }
                if (rs > 0 && ds > 0 && rs != ds) mismatched.add(f);
            }
        }
        int matched = apkCount - orphans.size() - mismatched.size();
        TextView sum = tv("目录里 " + apkCount + " 个 APK · 对得上 " + matched
                + " 个 · 孤儿 " + orphans.size() + " 个"
                + (mismatched.isEmpty() ? "" : " · 同名但内容不符 " + mismatched.size() + " 个"),
                11, (orphans.isEmpty() && mismatched.isEmpty()) ? C_MUTED : C_AMBER);
        sum.setPadding(0, dp(6), 0, 0);
        c.addView(sum);
        try {
            String record = "目录 " + apkCount + " 个 APK · 对得上 " + matched + " · 孤儿 " + orphans.size()
                    + (mismatched.isEmpty() ? "" : " · 内容不符 " + mismatched.size());
            prefs().edit().putString("auditSum", record).putLong("auditAt", System.currentTimeMillis()).apply();
        } catch (Throwable ignoredAudit) { }
        if (!mismatched.isEmpty()) {
            StringBuilder msb = new StringBuilder("同名但体积和记录不一样（记录里的那个已不在，或被别的包占了名字）：\n");
            int shownM = 0;
            for (String[] f : mismatched) {
                if (shownM >= 4) { msb.append("… 共 ").append(mismatched.size()).append(" 个\n"); break; }
                long ds = 0;
                try { ds = Long.parseLong(f[1]); } catch (Throwable ignored2) { }
                Long rs = known.get(f[0]);
                msb.append("· ").append(f[0]).append("：目录 ").append(sizeText(ds))
                   .append(" / 记录 ").append(sizeText(rs == null ? 0 : rs)).append("\n");
                shownM++;
            }
            TextView mt = tv(msb.toString(), 11, C_AMBER);
            mt.setPadding(0, dp(6), 0, 0);
            mt.setLineSpacing(dp(2), 1f);
            c.addView(mt);
            TextView mnote = tv("这几项不自动删：先确认是不是你手工放进来的。想收走就点下面的「移入备份」（改名成 .bak，文件不丢）。", 10, C_MUTED);
            mnote.setPadding(0, dp(2), 0, 0);
            c.addView(mnote);
            // v3.8.28：同名不符单独一组，一键改名入备份，不动内容
            TextView bak = pill("🧹 把这 " + mismatched.size() + " 个移入备份", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    shell("移入备份？", "会把下面这些包改名成 <原名>.bak：\n" + listNames(mismatched)
                            + "\n改名后它们不再参与对账，文件本身不删除，随时能改名回来。",
                            null, "移入备份", 0, new Act() {
                                @Override public void run() { bakMismatched(mismatched); }
                            }, "取消").show();
                }
            });
            bak.setTextSize(11);
            bak.setPadding(dp(8), dp(8), dp(8), dp(8));
            c.addView(bak, blockLp());
        }
        TextView note = tv("孤儿 = 目录里有这个包，但签名记录里找不到它（可能是手推进去的、记录被删过、或更早版本留下的）。", 10, C_MUTED);
        note.setPadding(0, dp(4), 0, 0);
        note.setLineSpacing(dp(2), 1f);
        c.addView(note);

        int shown = 0;
        for (String[] f : orphans) {
            if (shown >= 6) break;
            long sz0 = 0, mt0 = 0;
            try { sz0 = Long.parseLong(f[1]); } catch (Throwable ignored) { }
            try { mt0 = Long.parseLong(f[2]); } catch (Throwable ignored2) { }
            TextView r = tv("· " + f[0] + "\n    " + sizeText(sz0) + (mt0 > 0 ? " · " + timeFull(mt0) : ""), 11, C_MUTED);
            r.setPadding(0, dp(6), 0, 0);
            r.setLineSpacing(dp(2), 1f);
            c.addView(r);
            shown++;
        }
        if (orphans.size() > shown) {
            TextView more = tv("… 还有 " + (orphans.size() - shown) + " 个，清理时会一并删。", 10, C_MUTED);
            more.setPadding(0, dp(4), 0, 0);
            c.addView(more);
        }

        LinearLayout act = new LinearLayout(this);
        act.setOrientation(LinearLayout.HORIZONTAL);
        act.setPadding(0, dp(10), 0, 0);
        TextView rescan = pill("🔄 重新扫描", false, new View.OnClickListener() {
            @Override public void onClick(View v) { render(PAGE_HISTORY); }
        });
        rescan.setTextSize(12);
        act.addView(rescan, new LinearLayout.LayoutParams(0, dp(40), 1f));
        act.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
        TextView clean = pill("🗑 删掉孤儿包", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (orphans.isEmpty()) { toast("没有孤儿包，目录很干净"); return; }
                shell("删除 " + orphans.size() + " 个孤儿包？",
                        "这些包在签名记录里找不到对应条目：\n" + listNames(orphans)
                                + "\n删除不可恢复（不进回收站）。签名记录一条都不会动。"
                                + "\n删之前会先导一份「孤儿清理清单_时间.csv」到私钥目录，事后能查。",
                        null, "删除", 0, new Act() {
                            @Override public void run() { deleteOrphans(orphans); }
                        }, "取消").show();
            }
        });
        clean.setTextSize(12);
        act.addView(clean, new LinearLayout.LayoutParams(0, dp(40), 1f));
        c.addView(act);
        // v3.8.26：把历次「孤儿清理清单」读回来——删了什么、有没有又冒出来
        try {
            String hist = cleanHistoryLine();
            if (hist != null && hist.length() > 0) {
                TextView ch = tv(hist, 10, C_MUTED);
                ch.setPadding(0, dp(8), 0, 0);
                ch.setLineSpacing(dp(2), 1f);
                c.addView(ch);
            }
        } catch (Throwable ignoredCh) { }
        return c;
    }

    /**
     * v3.8.26：读私钥目录里的「孤儿清理清单_*.csv」，统计历史清理与「又冒出来」的包。
     * dirNow = 当前目录里存在的文件名集合（用来判断清单里的包是不是还在）。
     */
    String cleanHistoryLine() {
        Uri d2 = outDirUri();
        if (d2 == null) return null;
        final java.util.List<String[]> allOut = listOutFiles();
        java.util.Set<String> dirNow = new java.util.HashSet<String>();
        for (String[] oo : allOut) dirNow.add(oo[0]);
        int files = 0, names = 0, back = 0;
        String lastFile = null, lastTime = null;
        StringBuilder cameBack = new StringBuilder();
        for (String[] o : allOut) {
            String fn = o[0];
            if (!fn.startsWith("孤兒清理清單_") && !fn.startsWith("孤儿清理清单_")) continue;
            if (!fn.toLowerCase(Locale.US).endsWith(".csv")) continue;
            files++;
            if (lastFile == null || fn.compareTo(lastFile) > 0) {
                lastFile = fn;
                long mt = 0;
                try { mt = Long.parseLong(o[2]); } catch (Throwable ignoredMt) { }
                lastTime = mt > 0 ? timeFull(mt) : null;
            }
            try {
                Uri f = childFile(d2, fn);
                if (f == null) continue;
                java.io.InputStream is = getContentResolver().openInputStream(f);
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));
                String ln;
                while ((ln = br.readLine()) != null) {
                    if (ln.startsWith("删除时间")) continue;
                    String[] parts = ln.split(",");
                    if (parts.length < 2) continue;
                    String nm = parts[1].replace("\"", "").trim();
                    if (nm.length() == 0) continue;
                    names++;
                    if (dirNow != null && dirNow.contains(nm)) {
                        back++;
                        if (cameBack.length() < 80) {
                            if (cameBack.length() > 0) cameBack.append("、");
                            cameBack.append(nm);
                        }
                    }
                }
                br.close();
            } catch (Throwable ignoredRead) { }
        }
        if (files == 0) return null;
        StringBuilder sb = new StringBuilder();
        sb.append("🗂 历史清理 ").append(files).append(" 次 · 共删 ").append(names).append(" 个包");
        if (lastTime != null) sb.append(" · 最近 ").append(lastTime);
        if (back > 0) sb.append("\n⚠ 其中 ").append(back).append(" 个又回到目录里了：").append(cameBack);
        else sb.append("\n清单里的包当前都不在目录里（确实清掉了）");
        return sb.toString();
    }

    String listNames(java.util.List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String[] r : rows) {
            if (n >= 8) { sb.append("… 共 ").append(rows.size()).append(" 个"); break; }
            if (sb.length() > 0) sb.append("\n");
            sb.append("· ").append(r[0]);
            n++;
        }
        return sb.toString();
    }

    /** v3.8.33：按失败原因给对应的修复动作（列出受影响的包，再一键带到能修的地方） */
    void repairByCause(final int cls, java.util.List<String> rows) {
        final java.util.LinkedHashSet<String> pkgs = new java.util.LinkedHashSet<String>();
        for (String l : rows) {
            String[] f = l.split("\\|", 6);
            if (f.length > 2 && f[2] != null && f[2].length() > 0) pkgs.add(f[2]);
        }
        StringBuilder who = new StringBuilder();
        int n = 0;
        for (String p2 : pkgs) {
            if (n >= 6) { who.append("… 共 ").append(pkgs.size()).append(" 个"); break; }
            if (who.length() > 0) who.append("\n");
            who.append("· ").append(p2).append("（").append(appLabelOf(p2)).append("）");
            n++;
        }
        String title = "🩺 " + causeNameOf(cls) + " · " + pkgs.size() + " 个包";
        String tip;
        if (cls == 1) tip = "这类是「没允许安装未知应用」。点下面直接去开开关，开完回记录页重装即可。";
        else if (cls == 2) tip = "这类是「本机已装的包签名不一致」。系统一定拒绝覆盖，只能先卸载旧版（会清数据），再装这份。";
        else if (cls == 3) tip = "这类是「版本回退」。要么重新签一份版本号更高的包，要么先卸载本机更高版本。";
        else tip = "这类多是手动取消或 MIUI 风控。可去关于页「一键跑修复」复核三条前置，或用 adb 安装绕过风控。";
        if (pkgs.isEmpty()) who.append("（这批记录里没有可识别的包名）");
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView w = tv(who.toString(), 11, C_MUTED);
        w.setLineSpacing(dp(2), 1f);
        body.addView(w);
        if (cls == 1) {
            body.addView(pill("⚙ 去打开「安装未知应用」", true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dismissModal();
                    try {
                        Intent s2 = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        s2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(s2);
                    } catch (Throwable e) { errDialog("打不开授权页", String.valueOf(e.getMessage())); }
                }
            }), blockLp());
        } else if (cls == 2 && !pkgs.isEmpty()) {
            final String first = pkgs.iterator().next();
            body.addView(pill("🧹 去应用信息卸载「" + appLabelOf(first) + "」", true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dismissModal();
                    try {
                        Intent s2 = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + first));
                        s2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(s2);
                    } catch (Throwable e) { errDialog("打不开应用信息", String.valueOf(e.getMessage())); }
                }
            }), blockLp());
        } else if (cls == 3) {
            body.addView(pill("✍ 去签名一份更高版本", true, new View.OnClickListener() {
                @Override public void onClick(View v) { dismissModal(); render(PAGE_SIGN); }
            }), blockLp());
        } else {
            body.addView(pill("🩺 去关于页一键修复", true, new View.OnClickListener() {
                @Override public void onClick(View v) { dismissModal(); render(PAGE_ABOUT); }
            }), blockLp());
        }
        body.addView(pill("📋 复制这批包名", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                StringBuilder sb2 = new StringBuilder();
                for (String p3 : pkgs) { if (sb2.length() > 0) sb2.append("\n"); sb2.append(p3); }
                copyText(sb2.toString());
            }
        }), blockLp());
        shell(title, tip, body, "知道了", 0, new Act() {
            @Override public void run() { dismissModal(); }
        }, null).show();
    }

    /** v3.8.31：把「失败原因」归成四类，便于按类筛 */
    static int causeClassOf(String reason) {
        if (reason == null || reason.trim().length() == 0) return 5;
        String r = reason;
        if (r.contains("授权") || r.contains("未知应用") || r.contains("权限")) return 1;
        if (r.contains("签名") || r.contains("冲突")) return 2;
        if (r.contains("版本") || r.contains("回退")) return 3;
        if (r.contains("取消") || r.contains("风控") || r.contains("频繁")) return 4;
        return 5;
    }

    static String causeNameOf(int cls) {
        if (cls == 1) return "未授权";
        if (cls == 2) return "签名冲突";
        if (cls == 3) return "版本回退";
        if (cls == 4) return "取消或风控";
        if (cls == 5) return "其他/未知";
        return "全部原因";
    }

    /** v3.8.31：安装回执汇总页——按产物看装过几次、成功几次、最近结果；并统计历次回执 CSV */
    LinearLayout buildInstLogPage() {
        LinearLayout p = pageBox();
        p.addView(tv("数据来自本机安装回执与历次「批量装包回执」CSV；只记结果，不记你装了什么东西的内容。", 11, C_MUTED));

        // ① 本机回执（installlog）：新→旧
        java.util.LinkedHashMap<String, int[]> agg = new java.util.LinkedHashMap<String, int[]>();
        java.util.LinkedHashMap<String, Long> lastTs = new java.util.LinkedHashMap<String, Long>();
        java.util.LinkedHashMap<String, Boolean> lastOk = new java.util.LinkedHashMap<String, Boolean>();
        java.util.LinkedHashMap<String, String> lastCause = new java.util.LinkedHashMap<String, String>();
        int total = 0;
        for (String l : prefs().getString("installlog", "").split("\n")) {
            if (l.trim().length() == 0) continue;
            String[] f = l.split("\\|", 5);
            if (f.length < 4) continue;
            String name = f[2];
            total++;
            int[] c = agg.get(name);
            if (c == null) { c = new int[]{0, 0}; agg.put(name, c); }
            boolean ok = "1".equals(f[3]);
            if (ok) c[0]++; else c[1]++;
            long ts = 0;
            try { ts = Long.parseLong(f[0]); } catch (Throwable ignored) { }
            Long prev = lastTs.get(name);
            if (prev == null || ts > prev) {   // 只保留最新
                lastTs.put(name, ts);
                lastOk.put(name, ok);
                lastCause.put(name, f.length > 4 ? f[4] : "");
            }
        }

        // ② 历次批量回执 CSV：把「批量装包回执_*.csv」也读回来
        int csvFiles = 0, csvRows = 0, csvOk = 0, csvBad = 0;
        String csvLatest = null;
        Uri d2 = outDirUri();
        if (d2 != null) {
            java.util.List<String[]> all2 = listOutFiles();
            java.util.Collections.sort(all2, new java.util.Comparator<String[]>() {
                @Override public int compare(String[] a, String[] b) { return b[0].compareTo(a[0]); }
            });
            for (String[] o : all2) {
                String fn = o[0];
                if (!fn.startsWith("批量装包回执_") || !fn.toLowerCase(Locale.US).endsWith(".csv")) continue;
                csvFiles++;
                if (csvLatest == null) csvLatest = fn;
                try {
                    Uri f = childFile(d2, fn);
                    if (f == null) continue;
                    java.io.InputStream is = getContentResolver().openInputStream(f);
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));
                    String ln;
                    while ((ln = br.readLine()) != null) {
                        if (ln.startsWith("时间") || ln.trim().length() == 0) continue;
                        String[] parts = ln.split(",");
                        if (parts.length < 3) continue;
                        csvRows++;
                        String res = parts[2].replace("\"", "").trim();
                        if (res.contains("装上") && !res.contains("没装上")) csvOk++; else csvBad++;
                    }
                    br.close();
                } catch (Throwable ignoredRead) { }
            }
        }

        LinearLayout sum = card();
        TextView h = tv("📲 安装回执汇总", 13, C_TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        sum.addView(h);
        TextView s1 = tv("本机回执 " + total + " 条 · 涉及 " + agg.size() + " 个产物", 11,
                total > 80 ? C_AMBER : C_MUTED);
        s1.setPadding(0, dp(6), 0, 0);
        sum.addView(s1);
        if (total > 80) {
            TextView cap = tv("回执已经偏多（上限 120 条）：装过的包太多会挤掉旧的，建议在下面按产物清掉不再需要的。", 10, C_AMBER);
            cap.setPadding(0, dp(4), 0, 0);
            cap.setLineSpacing(dp(2), 1f);
            sum.addView(cap);
        }
        // v3.8.34：按天数裁旧回执——先算能省多少条，再让用户决定
        final long nowRef = System.currentTimeMillis();
        int old7 = 0, old30 = 0;
        for (String l : prefs().getString("installlog", "").split("\n")) {
            if (l.trim().length() == 0) continue;
            String[] f = l.split("\\|", 5);
            long ts0 = 0;
            try { ts0 = Long.parseLong(f[0]); } catch (Throwable ignored0) { }
            if (ts0 <= 0) continue;
            long age = nowRef - ts0;
            if (age > 7L * 24 * 3600 * 1000L) old7++;
            if (age > 30L * 24 * 3600 * 1000L) old30++;
        }
        LinearLayout trimRow = new LinearLayout(this);
        trimRow.setOrientation(LinearLayout.HORIZONTAL);
        trimRow.setPadding(0, dp(6), 0, 0);
        TextView t7 = pill("清掉 7 天前（" + old7 + "）", false, new View.OnClickListener() {
            @Override public void onClick(View v) { trimInstallLog(7); }
        });
        t7.setTextSize(11);
        trimRow.addView(t7, new LinearLayout.LayoutParams(0, dp(38), 1f));
        trimRow.addView(new View(this), new LinearLayout.LayoutParams(dp(6), dp(38)));
        TextView t30 = pill("清掉 30 天前（" + old30 + "）", false, new View.OnClickListener() {
            @Override public void onClick(View v) { trimInstallLog(30); }
        });
        t30.setTextSize(11);
        trimRow.addView(t30, new LinearLayout.LayoutParams(0, dp(38), 1f));
        sum.addView(trimRow);

        // v3.8.33：本机回执一键导出 CSV（不用只能看）
        sum.addView(pill("📤 导出本机回执 CSV", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (savedTree() == null) { toast("先授权保存目录，再导出"); return; }
                StringBuilder csv1 = new StringBuilder("时间,包名,产物,结果,原因\n");
                int cnt1 = 0;
                for (String l : prefs().getString("installlog", "").split("\n")) {
                    if (l.trim().length() == 0) continue;
                    String[] f = l.split("\\|", 5);
                    if (f.length < 4) continue;
                    long ts1 = 0;
                    try { ts1 = Long.parseLong(f[0]); } catch (Throwable ignored) { }
                    csv1.append(timeFull(ts1)).append(",\"")
                        .append(f[1].replace("\"", "'")).append("\",\"")
                        .append(f[2].replace("\"", "'")).append("\",")
                        .append("1".equals(f[3]) ? "装上" : "没装上").append(",\"")
                        .append(f.length > 4 ? f[4].replace("\"", "'") : "").append("\"\n");
                    cnt1++;
                }
                try {
                    String path = saveTextToFixed("安装回执_本机_" + stamp() + ".csv", "text/csv", csv1.toString());
                    toast("已导出 " + cnt1 + " 条：" + path);
                } catch (Throwable e) { errDialog("导出失败", String.valueOf(e.getMessage())); }
            }
        }), blockLp());
        String csvLine = csvFiles == 0 ? "还没导出过批量回执 CSV"
                : ("批量回执 " + csvFiles + " 份 · 共 " + csvRows + " 行（装上 " + csvOk + " / 没装上 " + csvBad + "）"
                    + (csvLatest == null ? "" : "\n最新一份 " + csvLatest));
        TextView s2 = tv(csvLine, 11, csvBad > 0 ? C_AMBER : C_MUTED);
        s2.setPadding(0, dp(4), 0, 0);
        s2.setLineSpacing(dp(2), 1f);
        sum.addView(s2);
        p.addView(sum, cardLp());

        if (agg.isEmpty()) {
            LinearLayout e = card();
            e.addView(tv("还没有安装回执。装过一次包（不论成败）就会留一条，批量装包跑完会多一份 CSV。", 12, C_MUTED));
            p.addView(e, cardLp());
            return p;
        }

        // v3.8.32：排序切换——新→旧 / 失败率高低 / 失败最多前 5
        LinearLayout sbar = new LinearLayout(this);
        sbar.setOrientation(LinearLayout.HORIZONTAL);
        sbar.setPadding(0, dp(8), 0, 0);
        final String[] sNames = {"新→旧", "失败率高→低", "失败最多前 5"};
        for (int si = 0; si < 3; si++) {
            final int sIdx = si;
            TextView sp = pill(sNames[si], instSort == si, new View.OnClickListener() {
                @Override public void onClick(View v) { instSort = sIdx; render(PAGE_INSTLOG); }
            });
            sp.setTextSize(11);
            sbar.addView(sp, new LinearLayout.LayoutParams(0, dp(38), 1f));
            if (si < 2) sbar.addView(new View(this), new LinearLayout.LayoutParams(dp(5), dp(38)));
        }
        p.addView(sbar);

        final java.util.List<String> order = new java.util.ArrayList<String>(agg.keySet());
        final java.util.Map<String, int[]> aggF = agg;
        final java.util.Map<String, Long> lastF = lastTs;
        java.util.Collections.sort(order, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) {
                int[] ca = aggF.get(a), cb = aggF.get(b);
                int ta = ca == null ? 0 : ca[0] + ca[1], tb = cb == null ? 0 : cb[0] + cb[1];
                int fa = ca == null ? 0 : ca[1], fb = cb == null ? 0 : cb[1];
                if (instSort == 1 || instSort == 2) {
                    // 失败率：失败数/总数，同率按失败数多的在前
                    double ra = ta == 0 ? 0 : (double) fa / ta;
                    double rb = tb == 0 ? 0 : (double) fb / tb;
                    if (ra != rb) return ra > rb ? -1 : 1;
                    if (fa != fb) return fa > fb ? -1 : 1;
                }
                Long la = lastF.get(a), lb = lastF.get(b);
                long xa = la == null ? 0 : la, xb = lb == null ? 0 : lb;
                return xa == xb ? 0 : (xa < xb ? 1 : -1);
            }
        });

        int shown = 0;
        int limit = instSort == 2 ? 5 : 30;
        for (final String nameKey : order) {
            if (shown >= limit) break;
            java.util.Map.Entry<String, int[]> en = new java.util.AbstractMap.SimpleEntry<String, int[]>(
                    nameKey, agg.get(nameKey));
            String name = en.getKey();
            int[] c = en.getValue();
            Boolean ok3 = lastOk.get(name);
            Long ts3 = lastTs.get(name);
            LinearLayout card1 = card();
            TextView n3 = tv(name, 13, C_TEXT);
            n3.setTypeface(Typeface.DEFAULT_BOLD);
            n3.setSingleLine(true);
            n3.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            card1.addView(n3);
            TextView c3 = tv("装过 " + (c[0] + c[1]) + " 次 · 成功 " + c[0] + " · 失败 " + c[1], 11,
                    c[1] > 0 ? C_AMBER : C_GREEN_LT);
            c3.setPadding(0, dp(4), 0, 0);
            card1.addView(c3);
            if (ts3 != null && ts3 > 0) {
                String cause = lastCause.get(name);
                TextView l3 = tv((ok3 != null && ok3 ? "✅ 最近装上了  " : "⚠ 最近没装上  ")
                        + timeFull(ts3) + (cause != null && cause.length() > 0 ? "\n原因 " + cause : ""), 11, C_MUTED);
                l3.setPadding(0, dp(4), 0, 0);
                l3.setLineSpacing(dp(2), 1f);
                card1.addView(l3);
            }
            // v3.8.32：按产物清掉旧回执（只清本机回执行，不动文件与签名记录）
            TextView clr3 = linkDanger("🗑 清掉这个产物的旧回执", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    shell("清掉旧回执？", name + "\n会把这个产物在本机的 " + (c[0] + c[1]) + " 条安装回执全部删掉。\n"
                                    + "只清回执，不动 APK 文件、不动签名记录。",
                            null, "清掉", 0, new Act() {
                                @Override public void run() { clearInstallLogOf(name); }
                            }, "取消").show();
                }
            });
            card1.addView(clr3);
            p.addView(card1, cardLp());
            shown++;
        }
        if (order.size() > shown) {
            p.addView(tv("… 还有 " + (order.size() - shown) + " 个产物未显示"
                    + (instSort == 2 ? "（当前只看失败最多前 5）" : "（本页最多列 30 个）"), 10, C_MUTED));
        }
        return p;
    }

    /** v3.8.34：按天数裁掉旧回执（days 天以前的全部删） */
    void trimInstallLog(final int days) {
        int cut = 0, kept = 0;
        for (String l : prefs().getString("installlog", "").split("\n")) {
            if (l.trim().length() == 0) continue;
            String[] f = l.split("\\|", 5);
            long ts0 = 0;
            try { ts0 = Long.parseLong(f[0]); } catch (Throwable ignored0) { }
            if (ts0 > 0 && System.currentTimeMillis() - ts0 > days * 24L * 3600L * 1000L) cut++; else kept++;
        }
        if (cut == 0) { toast(days + " 天前的回执一条都没有"); return; }
        shell("清掉 " + days + " 天前的回执？", "会删掉 " + cut + " 条旧回执，保留最近 " + days + " 天内的 " + kept + " 条。\n"
                        + "只清回执，不动 APK 文件与签名记录。",
                null, "清掉 " + cut + " 条", 0, new Act() {
                    @Override public void run() {
                        StringBuilder keep = new StringBuilder();
                        for (String l : prefs().getString("installlog", "").split("\n")) {
                            if (l.trim().length() == 0) continue;
                            String[] f = l.split("\\|", 5);
                            long ts0 = 0;
                            try { ts0 = Long.parseLong(f[0]); } catch (Throwable ignored0) { }
                            if (ts0 > 0 && System.currentTimeMillis() - ts0 > days * 24L * 3600L * 1000L) continue;
                            if (keep.length() > 0) keep.append("\n");
                            keep.append(l);
                        }
                        prefs().edit().putString("installlog", keep.toString()).apply();
                        toast("已清掉 " + days + " 天前的旧回执");
                        render(PAGE_INSTLOG);
                    }
                }, "取消").show();
    }

    /** v3.8.32：按产物清掉本机安装回执 */
    void clearInstallLogOf(String outName) {
        try {
            StringBuilder keep = new StringBuilder();
            int drop = 0;
            for (String l : prefs().getString("installlog", "").split("\n")) {
                if (l.trim().length() == 0) continue;
                String[] f = l.split("\\|", 5);
                if (f.length > 2 && outName.equals(f[2])) { drop++; continue; }
                if (keep.length() > 0) keep.append("\n");
                keep.append(l);
            }
            prefs().edit().putString("installlog", keep.toString()).apply();
            toast(drop == 0 ? "这个产物本来就没有回执" : "已清掉 " + drop + " 条回执");
        } catch (Throwable t) { errDialog("清理失败", String.valueOf(t.getMessage())); }
        render(PAGE_INSTLOG);
    }

    /** v3.8.29：备份产物（.bak）管理——恢复原名 / 彻底删除 */
    LinearLayout buildBakCard() {
        LinearLayout c = card();
        TextView h = tv("🗂 备份产物（.bak）", 13, C_TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(h);
        if (savedTree() == null) {
            TextView e = tv("还没授权保存目录，读不到备份。", 11, C_MUTED);
            e.setPadding(0, dp(6), 0, 0);
            c.addView(e);
            return c;
        }
        final java.util.List<String[]> baks = new java.util.ArrayList<String[]>();
        long vol = 0;
        long minMt = 0, maxMt = 0;
        int minIdx = -1, maxIdx = -1;
        try {
            for (String[] f : listOutFiles()) {
                String nm = f[0];
                if (nm == null || !nm.toLowerCase(Locale.US).endsWith(".apk.bak")) continue;
                baks.add(f);
                try { vol += Long.parseLong(f[1]); } catch (Throwable ignoredV) { }
            }
        } catch (Throwable ignoredList) { }
        // v3.8.31：按体积从大到小排——先看最占地方的那几个；v3.8.33：可切「按时间」
        java.util.Collections.sort(baks, new java.util.Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                if (bakSort == 1) {
                    long ma = 0, mb = 0;
                    try { ma = Long.parseLong(a[2]); } catch (Throwable ignoredM1) { }
                    try { mb = Long.parseLong(b[2]); } catch (Throwable ignoredM2) { }
                    return ma == mb ? 0 : (ma < mb ? 1 : -1);
                }
                long sa = 0, sb2 = 0;
                try { sa = Long.parseLong(a[1]); } catch (Throwable ignored) { }
                try { sb2 = Long.parseLong(b[1]); } catch (Throwable ignored) { }
                return sa == sb2 ? 0 : (sa < sb2 ? 1 : -1);
            }
        });
        for (int i = 0; i < baks.size(); i++) {
            long mt = 0;
            try { mt = Long.parseLong(baks.get(i)[2]); } catch (Throwable ignored) { }
            if (mt <= 0) continue;
            if (minIdx < 0 || mt < minMt) { minMt = mt; minIdx = i; }
            if (maxIdx < 0 || mt > maxMt) { maxMt = mt; maxIdx = i; }
        }
        if (baks.isEmpty()) {
            TextView e = tv("还没有备份。体检里「移入备份」会把同名但内容不符的包改名成 <原名>.bak 收在这里，"
                    + "文件不删，随时能恢复原名。", 11, C_MUTED);
            e.setPadding(0, dp(6), 0, 0);
            e.setLineSpacing(dp(2), 1f);
            c.addView(e);
            return c;
        }
        TextView sum = tv("共 " + baks.size() + " 个备份 · 合计 " + sizeText(vol)
                + "（按体积从大到小排；不参与体检对账，也不会被「删掉孤儿包」误删）", 11, C_MUTED);
        sum.setPadding(0, dp(6), 0, 0);
        sum.setLineSpacing(dp(2), 1f);
        c.addView(sum);
        if (minIdx >= 0 && maxIdx >= 0) {
            String big = baks.get(0)[0];
            TextView span = tv("最占地方 " + big + "（" + sizeText(parseLongSafe(baks.get(0)[1])) + "）"
                    + "\n最早备份 " + timeFull(minMt) + " · 最近备份 " + timeFull(maxMt), 10, C_MUTED);
            span.setPadding(0, dp(4), 0, 0);
            span.setLineSpacing(dp(2), 1f);
            c.addView(span);
        }
        // v3.8.33：排序切换
        LinearLayout sortRow = new LinearLayout(this);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setPadding(0, dp(6), 0, 0);
        final String[] bNames = {"按体积", "按时间"};
        for (int bi = 0; bi < 2; bi++) {
            final int bIdx = bi;
            TextView bp2 = pill(bNames[bi], bakSort == bi, new View.OnClickListener() {
                @Override public void onClick(View v) { bakSort = bIdx; render(current); }
            });
            bp2.setTextSize(11);
            sortRow.addView(bp2, new LinearLayout.LayoutParams(0, dp(36), 1f));
            if (bi == 0) sortRow.addView(new View(this), new LinearLayout.LayoutParams(dp(6), dp(36)));
        }
        c.addView(sortRow);

        // v3.8.30：一键全量处理
        final java.util.List<String[]> allBaks = new java.util.ArrayList<String[]>(baks);
        LinearLayout bulk = new LinearLayout(this);
        bulk.setOrientation(LinearLayout.HORIZONTAL);
        bulk.setPadding(0, dp(8), 0, dp(2));
        TextView allBack = pill("↩ 全部恢复原名（" + baks.size() + "）", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                shell("全部恢复原名？", "会把 " + allBaks.size() + " 个 .bak 全部去掉后缀改回 .apk：\n"
                                + listNames(allBaks) + "\n恢复后它们重新参与体检对账。",
                        null, "全部恢复", 0, new Act() {
                            @Override public void run() { bakBulk(allBaks, true); }
                        }, "取消").show();
            }
        });
        allBack.setTextSize(12);
        bulk.addView(allBack, new LinearLayout.LayoutParams(0, dp(40), 1f));
        bulk.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
        TextView pick = pill("☑ 勾选处理…", false, new View.OnClickListener() {
            @Override public void onClick(View v) { showBakPicker(allBaks); }
        });
        pick.setTextSize(12);
        c.addView(pick, blockLp());
        TextView allDel = pillDanger("🗑 全部删除", new View.OnClickListener() {
            @Override public void onClick(View v) {
                shell("全部删除 " + allBaks.size() + " 个备份？", "这些文件会被真删，不进回收站：\n"
                                + listNames(allBaks),
                        null, "全部删除", 0, new Act() {
                            @Override public void run() { bakBulk(allBaks, false); }
                        }, "取消").show();
            }
        });
        allDel.setTextSize(12);
        bulk.addView(allDel, new LinearLayout.LayoutParams(0, dp(40), 1f));
        c.addView(bulk);

        int shown = 0;
        for (final String[] f : baks) {
            if (shown >= bakShown) break;
            long sz0 = 0, mt0 = 0;
            try { sz0 = Long.parseLong(f[1]); } catch (Throwable ignored1) { }
            try { mt0 = Long.parseLong(f[2]); } catch (Throwable ignored2) { }
            final String bakName = f[0];
            final String origName = bakName.substring(0, bakName.length() - 4);
            TextView r = tv("· " + bakName + "\n    " + sizeText(sz0) + (mt0 > 0 ? " · " + timeFull(mt0) : ""), 11, C_MUTED);
            r.setPadding(0, dp(8), 0, 0);
            r.setLineSpacing(dp(2), 1f);
            c.addView(r);
            LinearLayout act = new LinearLayout(this);
            act.setOrientation(LinearLayout.HORIZONTAL);
            act.setPadding(0, dp(6), 0, 0);
            TextView backBtn = pill("↩ 恢复原名", false, new View.OnClickListener() {
                @Override public void onClick(View v) { restoreBak(bakName, origName); }
            });
            backBtn.setTextSize(12);
            act.addView(backBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
            act.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
            TextView delBtn = pillDanger("🗑 彻底删除", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    shell("彻底删除这个备份？", bakName + "\n删了就找不回来（不进回收站）。"
                            + "如果只是想让它在体检里重新对账，用「恢复原名」更稳。",
                            null, "删除", 0, new Act() {
                                @Override public void run() { deleteBak(bakName); }
                            }, "取消").show();
                }
            });
            delBtn.setTextSize(12);
            act.addView(delBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
            c.addView(act);
            shown++;
        }
        if (baks.size() > shown) {
            TextView more = tv("… 还有 " + (baks.size() - shown) + " 个未列出", 10, C_MUTED);
            more.setPadding(0, dp(6), 0, 0);
            c.addView(more);
            TextView moreBtn = pill("显示更多（再看 20 个）", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    bakShown = Math.min(bakShown + 20, 200);
                    render(current);
                }
            });
            moreBtn.setTextSize(12);
            c.addView(moreBtn, blockLp());
        } else if (bakShown > 10 && baks.size() > 10) {
            TextView reset = linkBtn("收起（回到只显示 10 个）", new View.OnClickListener() {
                @Override public void onClick(View v) { bakShown = 10; render(current); }
            });
            c.addView(reset);
        }
        return c;
    }

    /** v3.8.32：备份勾选弹窗——App 内勾选后批量恢复原名 / 批量删除，不用一条条点 */
    void showBakPicker(final java.util.List<String[]> rows) {
        if (rows == null || rows.isEmpty()) { toast("没有备份可选"); return; }
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(16));
        box.setBackground(bg(C_CARD2, dp(18), C_BORDER, dp(1)));
        TextView ttl = tv("勾选要处理的备份", 15, C_TEXT);
        ttl.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(ttl);
        TextView hint = tv("恢复原名 = 去掉 .bak 后缀，之后重新参与体检；删除 = 真删文件，不进回收站。", 11, C_MUTED);
        hint.setPadding(0, dp(6), 0, 0);
        hint.setLineSpacing(dp(2), 1f);
        box.addView(hint);

        final int cap = Math.min(rows.size(), 60);
        final boolean[] sel = new boolean[cap];
        // v3.8.33：把上次勾过的先还原（会话内记住，处理完自动清空）
        int recalled = 0;
        for (int i = 0; i < cap; i++) {
            if (bakSel.contains(rows.get(i)[0])) { sel[i] = true; recalled++; }
        }
        final TextView cnt = tv("已选 0 / " + cap, 11, C_MUTED);
        cnt.setPadding(0, dp(8), 0, 0);
        box.addView(cnt);
        final TextView[] rowViews = new TextView[cap];
        final Runnable sync = new Runnable() {
            @Override public void run() {
                int n = 0;
                for (boolean b : sel) if (b) n++;
                cnt.setText("已选 " + n + " / " + cap);
                cnt.setTextColor(n > 0 ? C_GREEN_LT : C_MUTED);
            }
        };
        final Runnable paint = new Runnable() {
            @Override public void run() {
                for (int i = 0; i < cap; i++) {
                    if (rowViews[i] == null) continue;
                    rowViews[i].setText((sel[i] ? "☑ " : "☐ ") + rows.get(i)[0]);
                    rowViews[i].setTextColor(sel[i] ? C_GREEN_LT : C_TEXT);
                }
            }
        };
        if (recalled > 0) {
            TextView rc = tv("已还原上次勾选的 " + recalled + " 个", 10, C_GREEN_LT);
            rc.setPadding(0, dp(4), 0, 0);
            box.addView(rc);
        }
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setPadding(0, dp(6), 0, 0);
        TextView allSel = pill("全选", false, new View.OnClickListener() {
            @Override public void onClick(View v) { for (int i = 0; i < cap; i++) sel[i] = true; paint.run(); sync.run(); rememberSel(rows, sel, cap); }
        });
        allSel.setTextSize(11);
        tools.addView(allSel, new LinearLayout.LayoutParams(0, dp(36), 1f));
        tools.addView(new View(this), new LinearLayout.LayoutParams(dp(6), dp(36)));
        TextView noneSel = pill("清空", false, new View.OnClickListener() {
            @Override public void onClick(View v) { for (int i = 0; i < cap; i++) sel[i] = false; paint.run(); sync.run(); rememberSel(rows, sel, cap); }
        });
        noneSel.setTextSize(11);
        tools.addView(noneSel, new LinearLayout.LayoutParams(0, dp(36), 1f));
        box.addView(tools);

        // v3.8.34：备份多时先按关键字过滤再勾，不用滚着找
        final EditText kw = input("按文件名过滤（留空显示全部）", "");
        kw.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        box.addView(kw);
        final TextView[] allRows2 = new TextView[cap];
        TextView applyKw = pill("过滤", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String q = kw.getText().toString().trim().toLowerCase(Locale.US);
                int vis = 0;
                for (int i = 0; i < cap; i++) {
                    if (allRows2[i] == null) continue;
                    boolean show = q.length() == 0 || rows.get(i)[0].toLowerCase(Locale.US).contains(q);
                    allRows2[i].setVisibility(show ? View.VISIBLE : View.GONE);
                    if (show) vis++;
                }
                toast("过滤后 " + vis + " 个（勾选状态保留）");
            }
        });
        applyKw.setTextSize(11);
        box.addView(applyKw, new LinearLayout.LayoutParams(MATCH, dp(36)));
        ScrollView sc = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < cap; i++) {
            final int idx = i;
            TextView r = tv("☐ " + rows.get(i)[0], 12, C_TEXT);
            r.setPadding(0, dp(10), 0, dp(10));
            r.setSingleLine(true);
            r.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            r.setClickable(true);
            r.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { sel[idx] = !sel[idx]; paint.run(); sync.run(); rememberSel(rows, sel, cap); }
            });
            rowViews[i] = r;
            allRows2[i] = r;
            list.addView(r, new LinearLayout.LayoutParams(MATCH, WRAP));
        }

        sc.addView(list);
        box.addView(sc, new LinearLayout.LayoutParams(MATCH, dp(230)));
        paint.run();
        sync.run();

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dp(10), 0, 0);
        TextView doBack = pill("↩ 恢复勾选的", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                java.util.List<String[]> picked = new java.util.ArrayList<String[]>();
                for (int i = 0; i < cap; i++) if (sel[i]) picked.add(rows.get(i));
                if (picked.isEmpty()) { toast("一个都没勾"); return; }
                d.dismiss();
                bakSel.clear();
                bakBulk(picked, true);
            }
        });
        doBack.setTextSize(12);
        btns.addView(doBack, new LinearLayout.LayoutParams(0, dp(44), 1f));
        btns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(44)));
        TextView doDel = pillDanger("🗑 删除勾选的", new View.OnClickListener() {
            @Override public void onClick(View v) {
                final java.util.List<String[]> picked = new java.util.ArrayList<String[]>();
                for (int i = 0; i < cap; i++) if (sel[i]) picked.add(rows.get(i));
                if (picked.isEmpty()) { toast("一个都没勾"); return; }
                d.dismiss();
                bakSel.clear();
                shell("删除这 " + picked.size() + " 个备份？", "真删文件、不进回收站：\n" + listNames(picked),
                        null, "删除", 0, new Act() {
                            @Override public void run() { bakBulk(picked, false); }
                        }, "取消").show();
            }
        });
        doDel.setTextSize(12);
        btns.addView(doDel, new LinearLayout.LayoutParams(0, dp(44), 1f));
        box.addView(btns);
        TextView close = linkBtn("取消", new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        box.addView(close);

        int width = (int) (getResources().getDisplayMetrics().widthPixels - dp(40));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0xAA000000);
        wrap.addView(box, new FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER));
        d.setContentView(wrap, new android.view.ViewGroup.LayoutParams(MATCH, MATCH));
        try {
            android.view.Window w = d.getWindow();
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF000000));
            w.setLayout(MATCH, MATCH);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        } catch (Throwable ignored) { }
        d.show();
    }

    /** v3.8.33：记住这次勾了哪些备份，关掉弹窗再进来还在 */
    void rememberSel(java.util.List<String[]> rows, boolean[] sel, int cap) {
        bakSel.clear();
        for (int i = 0; i < cap; i++) if (sel[i]) bakSel.add(rows.get(i)[0]);
    }

    /** v3.8.30：批量处理备份（true=全部恢复原名，false=全部删除） */
    void bakBulk(java.util.List<String[]> rows, boolean restore) {
        Uri d2 = outDirUri();
        if (d2 == null) { toast("读不到私钥目录"); return; }
        int ok = 0, fail = 0;
        StringBuilder bad = new StringBuilder();
        for (String[] r : rows) {
            String nm = r[0];
            try {
                Uri f = childFile(d2, nm);
                if (f == null) { fail++; continue; }
                if (restore) {
                    if (!nm.toLowerCase(Locale.US).endsWith(".bak")) { fail++; continue; }
                    String orig = nm.substring(0, nm.length() - 4);
                    Uri renamed = android.provider.DocumentsContract.renameDocument(getContentResolver(), f, orig);
                    if (renamed == null) { fail++; continue; }
                } else {
                    android.provider.DocumentsContract.deleteDocument(getContentResolver(), f);
                }
                ok++;
            } catch (Throwable t) {
                fail++;
                if (bad.length() < 120) bad.append(nm).append("：").append(t.getMessage()).append("\n");
            }
        }
        if (fail == 0) toast((restore ? "已全部恢复 " + ok + " 个" : "已全部删除 " + ok + " 个备份"));
        else errDialog(restore ? "恢复结果" : "删除结果", "成功 " + ok + " 个，失败 " + fail + " 个。\n" + bad);
        render(current);
    }

    /** v3.8.29：把 .bak 改回原名 */
    void restoreBak(String bakName, String origName) {
        Uri d2 = outDirUri();
        if (d2 == null) { toast("读不到私钥目录"); return; }
        try {
            Uri f = childFile(d2, bakName);
            if (f == null) { toast("目录里找不到 " + bakName); return; }
            Uri renamed = android.provider.DocumentsContract.renameDocument(getContentResolver(), f, origName);
            if (renamed == null) { errDialog("恢复失败", "文件管理器不允许改名，可在文件管理器里手动把 .bak 去掉。"); return; }
            toast("✅ 已恢复成 " + origName + "（会重新参与体检对账）");
        } catch (Throwable t) { errDialog("恢复失败", String.valueOf(t.getMessage())); }
        render(current);
    }

    /** v3.8.29：删掉一个 .bak 备份 */
    void deleteBak(String bakName) {
        Uri d2 = outDirUri();
        if (d2 == null) { toast("读不到私钥目录"); return; }
        try {
            Uri f = childFile(d2, bakName);
            if (f == null) { toast("目录里找不到 " + bakName); return; }
            android.provider.DocumentsContract.deleteDocument(getContentResolver(), f);
            toast("已删除 " + bakName);
        } catch (Throwable t) { errDialog("删除失败", String.valueOf(t.getMessage())); }
        render(current);
    }

    /** v3.8.28：把「同名但内容不符」的包改名成 .bak 收进备份（不删文件、不动记录） */
    void bakMismatched(java.util.List<String[]> rows) {
        Uri d2 = outDirUri();
        if (d2 == null) { toast("读不到私钥目录"); return; }
        int ok = 0, fail = 0;
        StringBuilder bad = new StringBuilder();
        for (String[] r : rows) {
            try {
                Uri f = childFile(d2, r[0]);
                if (f == null) { fail++; continue; }
                String newName = r[0] + ".bak";
                Uri renamed = android.provider.DocumentsContract.renameDocument(getContentResolver(), f, newName);
                if (renamed == null) { fail++; continue; }
                ok++;
            } catch (Throwable t) {
                fail++;
                if (bad.length() < 120) bad.append(r[0]).append("：").append(t.getMessage()).append("\n");
            }
        }
        if (fail == 0) toast("已改名入备份 " + ok + " 个（.bak，可改名回来）");
        else errDialog("备份结果", "成功 " + ok + " 个，失败 " + fail + " 个。\n失败多为文件管理器不给改名，可在文件管理器里手动改。\n" + bad);
        render(current);
    }

    void deleteOrphans(java.util.List<String[]> rows) {
        Uri d2 = outDirUri();
        if (d2 == null) { toast("读不到私钥目录"); return; }
        // v3.8.25：删之前先把这批文件名落成一个 CSV，事后能查「当初谁被删了」
        String listFile = null;
        try {
            StringBuilder sb = new StringBuilder("删除时间,文件名,体积(字节),修改时间\n");
            String stamp0 = timeFull(System.currentTimeMillis());
            for (String[] r : rows) {
                long sz0 = 0, mt0 = 0;
                try { sz0 = Long.parseLong(r[1]); } catch (Throwable ignored1) { }
                try { mt0 = Long.parseLong(r[2]); } catch (Throwable ignored2) { }
                sb.append(stamp0).append(",\"")
                  .append(r[0].replace("\"", "'")).append("\",")
                  .append(sz0).append(",")
                  .append(mt0 > 0 ? timeFull(mt0) : "").append("\n");
            }
            String fn0 = "孤儿清理清单_" + stamp().replace("-", "").replace(" ", "_").replace(":", "") + ".csv";
            Uri f0 = childFile(d2, fn0);
            if (f0 != null) {
                java.io.OutputStream os0 = getContentResolver().openOutputStream(f0);
                if (os0 != null) {
                    os0.write(sb.toString().getBytes("UTF-8"));
                    os0.close();
                }
                listFile = fn0;
            }
        } catch (Throwable ignoredList) { }
        int ok = 0, fail = 0;
        StringBuilder bad = new StringBuilder();
        for (String[] r : rows) {
            try {
                Uri f = childFile(d2, r[0]);
                if (f == null) { fail++; continue; }
                android.provider.DocumentsContract.deleteDocument(getContentResolver(), f);
                ok++;
            } catch (Throwable t) {
                fail++;
                if (bad.length() < 120) bad.append(r[0]).append("：").append(t.getMessage()).append("\n");
            }
        }
        String tail = listFile == null ? "" : "\n清单已存：下载/码仓/私钥/" + listFile;
        if (fail == 0) toast("已删除 " + ok + " 个孤儿包" + (listFile == null ? "" : "，清单已存"));
        else errDialog("清理结果", "成功 " + ok + " 个，失败 " + fail + " 个。" + tail + "\n" + bad);
        render(PAGE_HISTORY);
    }

    LinearLayout buildSignLogCard() {
        LinearLayout c = card();
        TextView h = tv("🔑 密钥使用日志（最近 8 条）", 13, C_TEXT);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(h);
        String raw = prefs().getString("signlog", "");
        java.util.List<String> rows = new java.util.ArrayList<String>();
        for (String l : raw.split("\n")) if (l.trim().length() > 0) rows.add(l);
        if (rows.isEmpty()) {
            TextView e = tv("还没有记录。签过一次就会在这里留一行：时间 · 密钥 · 包名 · 产物。", 11, C_MUTED);
            e.setPadding(0, dp(6), 0, 0);
            c.addView(e);
            return c;
        }
        StringBuilder allSb = new StringBuilder();
        int shown = 0;
        for (String l : rows) {
            String[] f = l.split("\\|", 6);
            if (f.length < 4) continue;
            if (shown >= 8) break;
            long ts0 = 0;
            try { ts0 = Long.parseLong(f[0]); } catch (Throwable ignoredTs) { }
            boolean ok0 = !(f.length > 4 && "0".equals(f[4]));
            StringBuilder one = new StringBuilder();
            one.append(ok0 ? "✅ " : "❌ ").append(timeFull(ts0)).append("  ·  ").append(f[1])
               .append("\n     ").append(f[2]).append("  →  ").append(f[3]);
            if (!ok0 && f.length > 5 && f[5].trim().length() > 0) {
                one.append("\n     原因：").append(f[5]);
            }
            TextView r = tv(one.toString(), 11, ok0 ? C_MUTED : C_RED);
            r.setPadding(0, dp(6), 0, 0);
            r.setLineSpacing(dp(2), 1f);
            c.addView(r);
            shown++;
        }
        for (String l : rows) {
            String[] f = l.split("\\|", 6);
            if (f.length < 4) continue;
            long ts1 = 0;
            try { ts1 = Long.parseLong(f[0]); } catch (Throwable ignoredTs1) { }
            boolean ok1 = !(f.length > 4 && "0".equals(f[4]));
            allSb.append(timeFull(ts1)).append("\t").append(ok1 ? "成功" : "失败").append("\t")
                 .append(f[1]).append("\t").append(f[2]).append("\t").append(f[3])
                 .append(f.length > 5 && f[5].length() > 0 ? "\t" + f[5] : "").append("\n");
        }
        final String allText = allSb.toString();
        LinearLayout act = new LinearLayout(this);
        act.setOrientation(LinearLayout.HORIZONTAL);
        act.setPadding(0, dp(10), 0, 0);
        TextView cp = pill("📋 复制全部日志", false, new View.OnClickListener() {
            @Override public void onClick(View v) { copyText(allText); }
        });
        cp.setTextSize(12);
        act.addView(cp, new LinearLayout.LayoutParams(0, dp(40), 1f));
        act.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
        TextView clr = pill("清空日志", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs().edit().remove("signlog").apply();
                toast("日志已清空（不影响签名记录与文件）");
                render(PAGE_HISTORY);
            }
        });
        clr.setTextSize(12);
        act.addView(clr, new LinearLayout.LayoutParams(0, dp(40), 1f));
        c.addView(act);
        TextView more = linkBtn("查看全部日志与导出 →", new View.OnClickListener() {
            @Override public void onClick(View v) { render(PAGE_LOG); }
        });
        more.setPadding(0, dp(8), 0, 0);
        c.addView(more);
        return c;
    }

    String nameOfRecord(String nm) { return nm == null ? "签名记录" : nm; }

    /** v3.8.20：密钥使用日志全量页——按别名/包名筛选、导 CSV、清空 */
    LinearLayout buildSignLogPage() {
        LinearLayout p = pageBox();
        p.addView(tv("记录只存本机：哪把密钥、什么时候、给哪个包签出了什么，含失败原因。最多留 300 条。", 11, C_MUTED));
        final java.util.List<String> all = new java.util.ArrayList<String>();
        String raw = prefs().getString("signlog", "");
        for (String l : raw.split("\n")) if (l.trim().length() > 0) all.add(l);
        if (all.isEmpty()) {
            LinearLayout c0 = card();
            c0.addView(tv("还没有日志。签过一次就会留一行；口令不对、写盘失败这类失败也会记下来。", 12, C_MUTED));
            p.addView(c0, cardLp());
            return p;
        }
        if (!logFailOnlyLoaded) { logFailOnly = prefs().getBoolean("logFailOnly", false); logFailOnlyLoaded = true; }
        final String qf = logFilter == null ? "" : logFilter.trim().toLowerCase(Locale.US);
        final java.util.List<String> rows = new java.util.ArrayList<String>();
        for (String l : all) {
            String[] c1 = l.split("\\|", 6);
            String hay = (c1.length > 1 ? c1[1] : "") + " " + (c1.length > 2 ? c1[2] : "")
                    + " " + (c1.length > 3 ? c1[3] : "");
            if (qf.length() == 0 || hay.toLowerCase(Locale.US).contains(qf)) {
                if (logFailOnly) {
                    String[] f4 = l.split("\\|", 6);
                    if (!(f4.length > 4 && "0".equals(f4[4]))) continue;
                    // v3.8.31：再按失败原因分类收敛
                    if (logCause != null && logCause.length() > 0) {
                        int cls = causeClassOf(f4.length > 5 ? f4[5] : "");
                        if (cls != Integer.parseInt(logCause)) continue;
                    }
                }
                rows.add(l);
            }
        }

        // v3.8.21：明细 / 按密钥汇总 两种视图
        LinearLayout vbar = new LinearLayout(this);
        vbar.setOrientation(LinearLayout.HORIZONTAL);
        vbar.setPadding(0, dp(8), 0, 0);
        // v3.8.24：三态视图——明细 / 按密钥 / 按包名
        final String[] vNames = {"明细", "按密钥", "按包名"};
        for (int vi = 0; vi < 3; vi++) {
            final int vIdx = vi;
            TextView vp = pill(vNames[vi], logView == vi, new View.OnClickListener() {
                @Override public void onClick(View v) { logView = vIdx; logSummary = (vIdx == 1); render(PAGE_LOG); }
            });
            vp.setTextSize(12);
            vbar.addView(vp, new LinearLayout.LayoutParams(0, dp(40), 1f));
            if (vi < 2) vbar.addView(new View(this), new LinearLayout.LayoutParams(dp(6), dp(40)));
        }
        p.addView(vbar);

        // v3.8.29：只看失败——和「明细/按密钥/按包名」叠加，不是互斥
        LinearLayout failRow = new LinearLayout(this);
        failRow.setOrientation(LinearLayout.HORIZONTAL);
        failRow.setPadding(0, dp(6), 0, 0);
        TextView failPill = pill(logFailOnly ? "❌ 只看失败（已开）" : "只看失败", logFailOnly, new View.OnClickListener() {
            @Override public void onClick(View v) {
                logFailOnly = !logFailOnly;
                prefs().edit().putBoolean("logFailOnly", logFailOnly).apply();
                render(PAGE_LOG);
            }
        });
        failPill.setTextSize(12);
        failRow.addView(failPill, new LinearLayout.LayoutParams(0, dp(40), 1f));
        p.addView(failRow);

        // v3.8.31：开着「只看失败」时，再按原因分类筛（未授权 / 签名冲突 / 版本回退 / 取消或风控）
        if (logFailOnly) {
            LinearLayout cbar = new LinearLayout(this);
            cbar.setOrientation(LinearLayout.HORIZONTAL);
            cbar.setPadding(0, dp(6), 0, 0);
            final String[] cKeys = new String[]{"", "1", "2", "3", "5"};
            final String[] cNames = new String[]{"全部", "未授权", "签名冲突", "版本回退", "其他/未知"};
            for (int ci = 0; ci < cKeys.length; ci++) {
                final String ck = cKeys[ci];
                boolean on = ck.equals(logCause == null ? "" : logCause);
                TextView cp2 = pill(cNames[ci], on, new View.OnClickListener() {
                    @Override public void onClick(View v) { logCause = ck; render(PAGE_LOG); }
                });
                cp2.setTextSize(10);
                cp2.setPadding(0, 0, 0, 0);
                cbar.addView(cp2, new LinearLayout.LayoutParams(0, dp(36), 1f));
                if (ci < cKeys.length - 1) cbar.addView(new View(this), new LinearLayout.LayoutParams(dp(4), dp(36)));
            }
            p.addView(cbar);
            // v3.8.33：选好原因后，直接给「按这类原因去处理」
            if (logCause != null && logCause.length() > 0) {
                p.addView(pill("🩺 按这类原因去处理", false, new View.OnClickListener() {
                    @Override public void onClick(View v) { repairByCause(Integer.parseInt(logCause), rows); }
                }), blockLp());
            }
        }

        LinearLayout fb = card();
        final EditText fIn = input("按密钥别名 / 包名 / 产物名筛选", logFilter == null ? "" : logFilter);
        fIn.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        fIn.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                logFilter = v.getText().toString().trim();
                render(PAGE_LOG);
                return true;
            }
        });
        fb.addView(fIn);
        LinearLayout fbs = new LinearLayout(this);
        fbs.setOrientation(LinearLayout.HORIZONTAL);
        fbs.setPadding(0, dp(8), 0, 0);
        TextView go = pill("筛选", false, new View.OnClickListener() {
            @Override public void onClick(View v) { logFilter = fIn.getText().toString().trim(); render(PAGE_LOG); }
        });
        fbs.addView(go, new LinearLayout.LayoutParams(0, dp(40), 1f));
        fbs.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
        TextView clr2 = pill("清除", false, new View.OnClickListener() {
            @Override public void onClick(View v) { logFilter = ""; fIn.setText(""); render(PAGE_LOG); }
        });
        fbs.addView(clr2, new LinearLayout.LayoutParams(0, dp(40), 1f));
        fb.addView(fbs);
        p.addView(fb, cardLp());

        // v3.8.34：失败 Top 3 原因小结（占失败总数比例），点一下直接按该类筛
        int failAll = 0;
        final int[] clsCnt = new int[6];
        for (String l : all) {
            String[] fa = l.split("\\|", 6);
            if (fa.length > 4 && "0".equals(fa[4])) {
                failAll++;
                clsCnt[causeClassOf(fa.length > 5 ? fa[5] : "")]++;
            }
        }
        if (failAll > 0) {
            LinearLayout tc = card();
            TextView th = tv("❌ 失败 Top 3 原因 · 共 " + failAll + " 次失败", 13, C_TEXT);
            th.setTypeface(Typeface.DEFAULT_BOLD);
            tc.addView(th);
            final int[] order = new int[]{1, 2, 3, 4, 5};
            for (int i = 0; i < order.length; i++) {
                for (int j = i + 1; j < order.length; j++) {
                    if (clsCnt[order[j]] > clsCnt[order[i]]) {
                        int t = order[i]; order[i] = order[j]; order[j] = t;
                    }
                }
            }
            int bars = 0;
            for (final int cl : order) {
                if (clsCnt[cl] == 0 || bars >= 3) continue;
                bars++;
                LinearLayout rowT = new LinearLayout(this);
                rowT.setOrientation(LinearLayout.HORIZONTAL);
                rowT.setGravity(Gravity.CENTER_VERTICAL);
                rowT.setPadding(0, dp(8), 0, 0);
                TextView nmT = tv(causeNameOf(cl), 11, C_TEXT);
                rowT.addView(nmT, new LinearLayout.LayoutParams(dp(88), WRAP));
                // 占比条
                LinearLayout barWrap = new LinearLayout(this);
                barWrap.setOrientation(LinearLayout.HORIZONTAL);
                TextView filled = new TextView(this);
                filled.setBackground(bg(C_AMBER, dp(4), C_AMBER, 0));
                int pct = (int) Math.round(clsCnt[cl] * 100.0 / failAll);
                barWrap.addView(filled, new LinearLayout.LayoutParams(0, dp(8), Math.max(1, pct)));
                TextView rest = new TextView(this);
                barWrap.addView(rest, new LinearLayout.LayoutParams(0, dp(8), Math.max(1, 100 - pct)));
                rowT.addView(barWrap, new LinearLayout.LayoutParams(0, WRAP, 1f));
                TextView valT = tv(" " + clsCnt[cl] + " 次 · " + pct + "%", 10, C_MUTED);
                rowT.addView(valT);
                rowT.setClickable(true);
                rowT.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        logFailOnly = true;
                        prefs().edit().putBoolean("logFailOnly", true).apply();
                        logCause = String.valueOf(cl);
                        logView = 0;
                        logSummary = false;
                        render(PAGE_LOG);
                    }
                });
                tc.addView(rowT);
            }
            TextView tipT = tv("点任意一条 → 自动切到「只看失败」并按该原因筛选", 10, C_MUTED);
            tipT.setPadding(0, dp(8), 0, 0);
            tc.addView(tipT);
            p.addView(tc, cardLp());
        }

        int nOk = 0, nBad = 0;
        for (String l : rows) {
            String[] f2 = l.split("\\|", 6);
            if (f2.length > 4 && "0".equals(f2[4])) nBad++; else nOk++;
        }
        TextView stat = tv((qf.length() == 0 ? "共 " + rows.size() + " 条" : "命中 " + rows.size() + " / " + all.size() + " 条")
                + " · ✅ " + nOk + " · ❌ " + nBad, 11, nBad > 0 ? C_AMBER : C_MUTED);
        stat.setPadding(0, dp(8), 0, dp(4));
        p.addView(stat);

        int shown = 0;
        if (logView == 0) for (final String l : rows) {
            final String[] f = l.split("\\|", 6);
            if (f.length < 4) continue;
            long tsx = 0;
            try { tsx = Long.parseLong(f[0]); } catch (Throwable ignored) { }
            final long ts = tsx;
            boolean ok2 = !(f.length > 4 && "0".equals(f[4]));
            LinearLayout c = card();
            TextView t1 = tv((ok2 ? "✅ " : "❌ ") + timeFull(ts) + "  ·  " + f[1], 12, ok2 ? C_TEXT : C_RED);
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            c.addView(t1);
            TextView t2 = tv(f[2] + "  →  " + f[3], 11, C_MUTED);
            t2.setPadding(0, dp(4), 0, 0);
            c.addView(t2);
            if (!ok2 && f.length > 5 && f[5].trim().length() > 0) {
                TextView t3 = tv("原因：" + f[5], 11, C_RED);
                t3.setPadding(0, dp(4), 0, 0);
                c.addView(t3);
            }
            c.setClickable(true);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    copyText(timeFull(ts) + "\t" + f[1] + "\t" + f[2] + "\t" + f[3]
                            + (f.length > 5 && f[5].length() > 0 ? "\t" + f[5] : ""));
                }
            });
            p.addView(c, cardLp());
            if (++shown >= 120) break;
        }

        if (logView == 1 || logView == 2) {
            // 汇总：谁用过、几次、最近一次、成功/失败各几（logView=1 按密钥，2 按包名）
            java.util.LinkedHashMap<String, int[]> agg = new java.util.LinkedHashMap<String, int[]>();
            java.util.LinkedHashMap<String, Long> lastTs = new java.util.LinkedHashMap<String, Long>();
            java.util.LinkedHashMap<String, String> lastWhat = new java.util.LinkedHashMap<String, String>();
            for (String l : rows) {
                String[] f4 = l.split("\\|", 6);
                if (f4.length < 4) continue;
                String gkey = logView == 2 ? f4[2] : f4[1];
                int[] c4 = agg.get(gkey);
                if (c4 == null) { c4 = new int[]{0, 0}; agg.put(gkey, c4); }
                long t4 = 0;
                try { t4 = Long.parseLong(f4[0]); } catch (Throwable ignoredT4) { }
                boolean ok4 = !(f4.length > 4 && "0".equals(f4[4]));
                if (ok4) c4[0]++; else c4[1]++;
                Long prev = lastTs.get(gkey);
                if (prev == null || t4 > prev) {
                    lastTs.put(gkey, t4);
                    lastWhat.put(gkey, logView == 2
                            ? (f4[1] + " 签的 → " + f4[3])
                            : (f4[2] + " → " + f4[3]));
                }
            }
            for (java.util.Map.Entry<String, int[]> e : agg.entrySet()) {
                LinearLayout c5 = card();
                TextView t5 = tv(e.getKey(), 13, C_TEXT);
                t5.setTypeface(Typeface.DEFAULT_BOLD);
                c5.addView(t5);
                // v3.8.30：只看失败时汇总只报失败次数，避免「签名 0 次」这种无意义行
                TextView s5 = tv(logFailOnly
                        ? "失败 " + e.getValue()[1] + " 次（只统计失败）"
                        : "签名 " + e.getValue()[0] + " 次 · 失败 " + e.getValue()[1] + " 次", 11,
                        e.getValue()[1] > 0 ? C_AMBER : C_GREEN_LT);
                s5.setPadding(0, dp(4), 0, 0);
                c5.addView(s5);
                Long lt = lastTs.get(e.getKey());
                if (lt != null) {
                    TextView l5 = tv((logFailOnly ? "最近一次失败  " : "最近一次  ") + timeFull(lt)
                            + "\n" + lastWhat.get(e.getKey()), 11, C_MUTED);
                    l5.setPadding(0, dp(4), 0, 0);
                    l5.setLineSpacing(dp(2), 1f);
                    c5.addView(l5);
                }
                final String k5 = e.getKey();
                c5.setClickable(true);
                c5.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { logFilter = k5; logView = 0; logSummary = false; render(PAGE_LOG); }
                });
                p.addView(c5, cardLp());
            }
        }

        LinearLayout act = new LinearLayout(this);
        act.setOrientation(LinearLayout.HORIZONTAL);
        act.setPadding(0, dp(10), 0, 0);
        // v3.8.28：导出跟着当前视图走——明细 / 按密钥 / 按包名各一种表头
        String expBase = logView == 0 ? "导出明细 CSV"
                : (logView == 1 ? "导出按密钥汇总 CSV" : "导出按包名汇总 CSV");
        if (logFailOnly) expBase = expBase.replace(" CSV", "（只看失败）CSV");
        TextView exp = pill(expBase, false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                StringBuilder sb = new StringBuilder();
                String fnTail;
                if (logView == 0) {
                    sb.append("时间,结果,密钥,包名,产物,原因\n");
                    for (String l : rows) {
                        String[] f = l.split("\\|", 6);
                        if (f.length < 4) continue;
                        long ts = 0;
                        try { ts = Long.parseLong(f[0]); } catch (Throwable ignored) { }
                        sb.append(timeFull(ts)).append(",")
                          .append(f.length > 4 && "0".equals(f[4]) ? "失败" : "成功").append(",\"")
                          .append(f[1].replace("\"", "'")).append("\",\"")
                          .append(f[2].replace("\"", "'")).append("\",\"")
                          .append(f[3].replace("\"", "'")).append("\",\"")
                          .append(f.length > 5 ? f[5].replace("\"", "'") : "").append("\"\n");
                    }
                    fnTail = "明细";
                } else {
                    java.util.LinkedHashMap<String, int[]> aggE = new java.util.LinkedHashMap<String, int[]>();
                    java.util.LinkedHashMap<String, Long> lastE = new java.util.LinkedHashMap<String, Long>();
                    java.util.LinkedHashMap<String, String> lastCauseE = new java.util.LinkedHashMap<String, String>();
                    for (String l : rows) {
                        String[] f = l.split("\\|", 6);
                        if (f.length < 4) continue;
                        String gk = logView == 2 ? f[2] : f[1];
                        int[] cE = aggE.get(gk);
                        if (cE == null) { cE = new int[]{0, 0}; aggE.put(gk, cE); }
                        boolean okE = !(f.length > 4 && "0".equals(f[4]));
                        if (okE) cE[0]++; else cE[1]++;
                        long tsE = 0;
                        try { tsE = Long.parseLong(f[0]); } catch (Throwable ignored) { }
                        Long pr = lastE.get(gk);
                        if (pr == null || tsE > pr) {
                            lastE.put(gk, tsE);
                            // v3.8.32：记下最近一次失败的原因分类，写进导出末列
                            lastCauseE.put(gk, okE ? "" : causeNameOf(causeClassOf(f.length > 5 ? f[5] : "")));
                        }
                    }
                    if (logFailOnly) {
                        sb.append(logView == 2 ? "包名,失败次数,最近一次失败,主要原因\n" : "密钥,失败次数,最近一次失败,主要原因\n");
                    } else {
                        sb.append(logView == 2 ? "包名,签名次数,失败次数,最近一次,主要原因\n" : "密钥,签名次数,失败次数,最近一次,主要原因\n");
                    }
                    for (java.util.Map.Entry<String, int[]> e2 : aggE.entrySet()) {
                        Long lt2 = lastE.get(e2.getKey());
                        String causeCell = lastCauseE.get(e2.getKey());
                        if (logFailOnly) {
                            sb.append("\"").append(e2.getKey().replace("\"", "'")).append("\",")
                              .append(e2.getValue()[1]).append(",\"")
                              .append(lt2 == null ? "" : timeFull(lt2)).append("\",\"")
                              .append(causeCell == null ? "" : causeCell).append("\"\n");
                        } else {
                            sb.append("\"").append(e2.getKey().replace("\"", "'")).append("\",")
                              .append(e2.getValue()[0]).append(",")
                              .append(e2.getValue()[1]).append(",\"")
                              .append(lt2 == null ? "" : timeFull(lt2)).append("\",\"")
                              .append(causeCell == null ? "" : causeCell).append("\"\n");
                        }
                    }
                    fnTail = (logView == 2 ? "按包名汇总" : "按密钥汇总") + (logFailOnly ? "_只看失败" : "");
                }
                try {
                    String path2 = saveTextToFixed("密钥使用日志_" + fnTail + "_" + stamp() + ".csv",
                            "text/csv", sb.toString());
                    toast("已导出：" + path2);
                } catch (Throwable t) { errDialog("导出失败", String.valueOf(t.getMessage())); }
            }
        });
        exp.setTextSize(12);
        act.addView(exp, new LinearLayout.LayoutParams(0, dp(40), 1f));
        act.addView(new View(this), new LinearLayout.LayoutParams(dp(8), dp(40)));
        TextView wipe = pill("清空日志", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs().edit().remove("signlog").apply();
                toast("日志已清空（签名记录与文件都不动）");
                render(PAGE_LOG);
            }
        });
        wipe.setTextSize(12);
        act.addView(wipe, new LinearLayout.LayoutParams(0, dp(40), 1f));
        p.addView(act);
        return p;
    }

    /** v3.8.19：从已签产物里取包名（日志用），失败返回 "?" */
    String pkgNameOf(byte[] apk) {
        try {
            ApkMeta m = metaOf(apk);
            return m == null || m.pkg == null ? "?" : m.pkg;
        } catch (Throwable t) { return "?"; }
    }

    // ================= v3.8.3：安装前冲突预检 =================

    /** APK 头里的身份信息（包名 / 版本 / 签名证书 SHA-256 前 8 字节） */
    static final class ApkMeta {
        String pkg;
        long vc = -1;
        String ver;
        String cert;
        String err;
    }

    static String sha256Hex(byte[] b) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(b);
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Throwable t) { return ""; }
    }

    /** 读待装 APK 的包名/版本/证书 */
    ApkMeta metaOf(byte[] data) {
        ApkMeta m = new ApkMeta();
        try {
            File f = new File(getCacheDir(), "meta-chk.apk");
            writeAll(f, data);
            PackageInfo pi = getPackageManager()
                    .getPackageArchiveInfo(f.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
            f.delete();
            if (pi == null) { m.err = "系统读不出这个 APK 的包信息（不是完整 APK，或已损坏）"; return m; }
            m.pkg = pi.packageName;
            m.vc = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            m.ver = pi.versionName;
            StringBuilder hx = new StringBuilder();
            if (pi.signingInfo != null) {
                android.content.pm.Signature[] sa = pi.signingInfo.getApkContentsSigners();
                if (sa != null && sa.length > 0) hx.append(sha256Hex(sa[0].toByteArray()));
            }
            m.cert = shortFp(hx.toString());
        } catch (Throwable t) {
            m.err = "解析失败：" + t;
        }
        return m;
    }

    /** 本机已装同名包的版本与证书；未安装返回 null */
    /** v3.8.8：查询其他包时若被「包可见性」挡住，这里留原始异常，界面能说清原因 */
    String lastPmErr = null;
    ApkMeta installedOf(String pkg) {
        if (pkg == null) return null;
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
            ApkMeta m = new ApkMeta();
            m.pkg = pi.packageName;
            m.vc = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            m.ver = pi.versionName;
            StringBuilder hx = new StringBuilder();
            if (pi.signingInfo != null) {
                android.content.pm.Signature[] sa = pi.signingInfo.getApkContentsSigners();
                if (sa != null && sa.length > 0) hx.append(sha256Hex(sa[0].toByteArray()));
            }
            m.cert = shortFp(hx.toString());
            lastPmErr = null;
            return m;
        } catch (Throwable t) {
            lastPmErr = String.valueOf(t);
            return null;
        }
    }

    /** 指纹缩成 xx:xx:xx:xx 便于肉眼比 */
    static String shortFp(String hex) {
        if (hex == null || hex.length() < 8) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i += 2) {
            if (sb.length() > 0) sb.append(':');
            sb.append(hex.substring(i, i + 2).toUpperCase(Locale.US));
        }
        return sb.toString();
    }

    /** 判定：'ok' 可直接装 / 'conflict' 签名不一致 / 'downgrade' 版本回退 / 'unknown' */
    String judgeInstall(ApkMeta target, ApkMeta installed) {
        if (target == null || target.err != null) return "unknown";
        if (installed == null) return "ok";
        if (target.cert != null && target.cert.length() > 0
                && installed.cert != null && installed.cert.length() > 0
                && !target.cert.equalsIgnoreCase(installed.cert)) return "conflict";
        if (target.vc >= 0 && installed.vc >= 0 && target.vc < installed.vc) return "downgrade";
        return "ok";
    }

    /** 签名完成卡上多给一行：这份包装上去会遇到什么 */
    String metaLine(byte[] apk) {
        ApkMeta t = metaOf(apk);
        if (t == null || t.err != null) return "目标包  读取失败（可能不是标准 APK）";
        ApkMeta in = installedOf(t.pkg);
        String r = judgeInstall(t, in);
        StringBuilder sb = new StringBuilder();
        sb.append("目标包  ").append(t.pkg).append(" · ").append(t.ver).append("（").append(t.vc).append("）");
        if (in == null) {
            sb.append("\n预检  本机没装这个包，可直接安装");
        } else if ("conflict".equals(r)) {
            sb.append("\n预检  ⚠ 本机已装同名包，签名不一致（本包 ").append(t.cert)
                    .append(" / 已装 ").append(in.cert).append("）")
                    .append("\n      系统一定拒绝覆盖安装，只能先卸载已装应用再装（会清掉它的数据）");
        } else if ("downgrade".equals(r)) {
            sb.append("\n预检  ⚠ 本机已装更高版本 ").append(in.ver).append("（").append(in.vc)
                    .append("），装这份会被拦「已安装更高版本」，需先卸载旧版");
        } else {
            sb.append("\n预检  本机已装同名包且签名一致，可以直接覆盖安装");
        }
        return sb.toString();
    }

    /** v3.8.3：点「直接安装」先跑预检，冲突时把原因说清楚，并给一键去卸载 */
    void installSigned() {
        if (signOutBytes == null) { toast("还没有签名结果"); return; }
        final ApkMeta t = metaOf(signOutBytes);
        if (t == null || t.err != null) {
            errDialog("这份包可能装不上", (t == null ? "解析失败" : t.err)
                    + "\n\n不是标准单 APK（例如只有拆分包、或文件被截断）时，系统安装器只会笼统报「安装失败」。");
            return;
        }
        final ApkMeta in = installedOf(t.pkg);
        final String r = judgeInstall(t, in);
        if ("ok".equals(r)) { installNow(); return; }

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        TextView why = tv("目标包  " + t.pkg + " · " + t.ver + "（" + t.vc + "）"
                + "\n本机已装  " + in.ver + "（" + in.vc + "）"
                + "\n本包签名  " + t.cert
                + "\n已装签名  " + in.cert
                + "\n\n"
                + ("conflict".equals(r)
                    ? "签名不一致 = 系统认定这是「另一个应用」，覆盖安装一定失败（小米安装器只会显示「安装失败」，不给原因）。"
                    : "这是版本回退，系统默认拦截「已安装更高版本」。")
                + "\n只能先卸载本机已装的「" + appLabelOf(t.pkg) + "」，再装这份（卸载会清掉它的数据与登录状态）。",
                12, C_TEXT);
        why.setLineSpacing(dp(3), 1f);
        body.addView(why);

        TextView go = pill("🧹 去卸载已装的「" + appLabelOf(t.pkg) + "」（卸完自动接着装）", false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        pendingPkg = t.pkg;
                        pendingFp = t.cert;
                        pendingAutoInstall = true;
                        pendingNotified = false;
                        persistPending();
                        try {
                            Intent s = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + t.pkg));
                            s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(s);
                        } catch (Throwable e) {
                            pendingAutoInstall = false;
                            toast("打不开应用信息页：" + e);
                        }
                    }
                });
        go.setPadding(dp(10), dp(10), dp(10), dp(10));
        body.addView(go, blockLp());

        modal = shell("⚠ 这份包装不上的原因", null, body, "仍然尝试安装", 0, new Act() {
            @Override public void run() { dismissModal(); installNow(); }
        }, "取消");
        modal.show();
    }

    String appLabelOf(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Throwable t) { return pkg; }
    }

    /** v3.8.1：签名包写进 cache/out，交给壳内 OutProvider（targetSdk 34 不能用 file://） */
    void installNow() {
        final String fn = outFileName();
        dismissModal();
        // v3.8.2：没开「安装未知应用」时先去授权，再回来点一次即可
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                // v3.8.9：不再弹模态打断流程，记下待装包，授权页回来后自动续装
                ApkMeta tm = metaOf(signOutBytes);
                if (tm != null && tm.err == null) {
                    pendingPkg = tm.pkg;
                    pendingFp = tm.cert;
                }
                pendingGrant = true;
                pendingAutoInstall = true;
                pendingNotified = true;   // 卸载分支别再提示一遍
                persistPending();
                toast("请把「允许来自此来源的应用」打开，返回后自动接着装");
                try {
                    Intent s = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName()));
                    s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(s);
                } catch (Throwable e) {
                    pendingGrant = false;
                    errDialog("打不开授权页",
                            "请手动到 设置 → 应用 → 码仓钥匙箱 → 安装未知应用，允许后回来点「直接安装」。\n原始信息：" + e);
                }
                return;
            }
        } catch (Throwable ignored) { }
        try {
            // v3.8.1：Provider 已移入壳 dex（壳在 createProvider 之前就加载），业务侧只按 URI 字符串引用
            java.io.File dir = new java.io.File(getCacheDir(), "out");
            if (!dir.exists()) dir.mkdirs();
            for (java.io.File old : dir.listFiles()) {
                if (old.getName().toLowerCase(Locale.US).endsWith(".apk")) old.delete();
            }
            final java.io.File f = new java.io.File(dir, fn);
            writeAll(f, signOutBytes);
            Uri u = Uri.parse("content://com.macang.keyvault.out/out/" + Uri.encode(fn));
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            ApkMeta tm2 = metaOf(signOutBytes);
            if (tm2 != null && tm2.err == null) {
                pendingPkg = tm2.pkg;
                pendingFp = tm2.cert;
                pendingInstalling = true;
                pendingSince = System.currentTimeMillis();
                pendingAutoInstall = false;
                pendingNotified = false;
            }
            persistPending();
            startActivity(i);
            toast("已交给系统安装器：" + fn);
        } catch (final Throwable t) {
            errDialog("拉起安装器失败",
                    "本机可能没开启「安装未知应用」权限，或系统安装器不接受该文件。\n"
                            + "可点「另存为文件」保存到下载目录，再用文件管理器点开安装。\n"
                            + "若系统弹「频繁安装应用」风控，点验证通过或隔几小时再装。\n原始信息：" + t);
        }
    }

    void startSaveSigned() {
        if (signOutBytes == null) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/vnd.android.package-archive");
        i.putExtra(Intent.EXTRA_TITLE, outFileName());
        // v3.8.2：保存对话框默认落在「下载 / Download」，和提示文案一致，省得用户到处找
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            i.putExtra("android.provider.extra.INITIAL_URI",
                    Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));
        }
        try { startActivityForResult(i, REQ_SIGN_SAVE); }
        catch (Throwable t) { errDialog("无法打开保存对话框", String.valueOf(t.getMessage())); }
    }

    // ============ v3.8.4：「下载/码仓/私钥」固定保存目录（一次授权，长期可用） ============

    static final String SUB1 = "码仓";
    static final String SUB2 = "私钥";
    static final String DIR_MIME = "vnd.android.document/directory";

    android.content.SharedPreferences prefs() {
        return getSharedPreferences("kv", MODE_PRIVATE);
    }

    String savedTree() { return prefs().getString("saveTree", null); }

    /** 让用户一次性授权「下载」目录；之后所有签名包自动存 Download/码仓/私钥 */
    void pickSaveTree() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        if (Build.VERSION.SDK_INT >= 26) {
            i.putExtra("android.provider.extra.INITIAL_URI",
                    Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));
        }
        try { startActivityForResult(i, REQ_SAVE_TREE); }
        catch (Throwable t) { errDialog("无法打开目录授权", String.valueOf(t.getMessage())); }
    }

    void onSaveTreePicked(Uri treeUri, int flags) {
        try {
            int take = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (take == 0) take = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            getContentResolver().takePersistableUriPermission(treeUri, take);
        } catch (Throwable ignored) { }
        prefs().edit().putString("saveTree", treeUri.toString()).apply();
        signSavedTo = null;
        render(current);
        toast("✅ 已授权保存目录，以后签名包会直接存到「下载/码仓/私钥」");
    }

    /** 目录显示名（用于判断用户选的是不是「码仓」这一层） */
    String docName(Uri docUri) {
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(docUri,
                    new String[]{android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Throwable ignored) {
        } finally { if (c != null) c.close(); }
        return "";
    }

    /** v3.8.10：在授权目录下找同名文件（用于覆盖写，避免生成 xxx-signed (1).apk） */
    Uri childFile(Uri parentDoc, String name) {
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(
                    android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                            parentDoc, android.provider.DocumentsContract.getDocumentId(parentDoc)),
                    new String[]{"document_id", android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null, null, null);
            if (c != null) {
                while (c.moveToNext()) {
                    if (name.equals(c.getString(1))) {
                        return android.provider.DocumentsContract.buildDocumentUriUsingTree(parentDoc, c.getString(0));
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally { if (c != null) c.close(); }
        return null;
    }

    /** 在授权目录下找到/新建子目录 */
    Uri childDir(Uri parentDoc, String name) throws Exception {
        android.database.Cursor c = getContentResolver().query(
                android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                        parentDoc, android.provider.DocumentsContract.getDocumentId(parentDoc)),
                new String[]{"document_id", android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null);
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    if (name.equals(c.getString(1)) && DIR_MIME.equals(c.getString(2))) {
                        return android.provider.DocumentsContract.buildDocumentUriUsingTree(parentDoc, c.getString(0));
                    }
                }
            } finally { c.close(); }
        }
        return android.provider.DocumentsContract.createDocument(getContentResolver(), parentDoc, DIR_MIME, name);
    }

    /** v3.8.8：输出文件名统一出口，已带 -signed 的不再叠加 */
    String outFileName() { return outNameFor(signSrcName); }

    /** v3.8.13⑤：批量签名也要按各自原文件名出产物 */
    String outNameFor(String srcName) {
        String base = srcName == null ? "app" : srcName;
        if (base.toLowerCase(Locale.US).endsWith(".apk")) base = base.substring(0, base.length() - 4);
        base = safeName(base);
        if (base.toLowerCase(Locale.US).endsWith("-signed")) return base + ".apk";
        return base + "-signed.apk";
    }

    /** v3.8.27：给一个私钥目录里还不存在的产物名（x-signed.apk → x-signed-2.apk → -3…） */
    String freeOutName(String base) {
        java.util.Set<String> have = new java.util.HashSet<String>();
        try { for (String[] o : listOutFiles()) have.add(o[0].toLowerCase(Locale.US)); } catch (Throwable ignored) { }
        if (!have.contains(base.toLowerCase(Locale.US))) return base;
        String head = base;
        String tail = ".apk";
        int dot = base.lastIndexOf('.');
        if (dot > 0) { head = base.substring(0, dot); tail = base.substring(dot); }
        for (int i = 2; i < 100; i++) {
            String cand = head + "-" + i + tail;
            if (!have.contains(cand.toLowerCase(Locale.US))) return cand;
        }
        return head + "-" + System.currentTimeMillis() + tail;
    }

    /** 保存到 Download/码仓/私钥/<原名>-signed.apk，返回落盘路径文案 */
    String saveToFixedDir() throws Exception {
        return saveBytesToFixed(outFileName(), signOutBytes);
    }

    /** v3.8.13⑤：把任意一份产物按给定文件名覆盖写到 下载/码仓/私钥 */
    String saveBytesToFixed(String fn, byte[] bytes) throws Exception {
        String t = savedTree();
        if (t == null) throw new IllegalStateException("还没授权保存目录");
        Uri tree = Uri.parse(t);
        String docId = android.provider.DocumentsContract.getTreeDocumentId(tree);
        Uri root = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        String treeName = docName(root);
        Uri d1 = SUB1.equals(treeName) ? root : childDir(root, SUB1);
        Uri d2 = childDir(d1, SUB2);
        // v3.8.12：记住「私钥」目录的 documentId，下次「打开目录」直接落到这里
        try {
            prefs().edit().putString("saveDirId",
                    android.provider.DocumentsContract.getDocumentId(d2)).apply();
        } catch (Throwable ignored) { }

        // v3.8.10：同名文件已存在就直接覆盖写（用户要求「已有签名包则覆盖」），不再生成 (1)(2)
        Uri existing = childFile(d2, fn);
        Uri target = existing != null ? existing
                : android.provider.DocumentsContract.createDocument(getContentResolver(), d2,
                        "application/vnd.android.package-archive", fn);
        if (bytes == null || bytes.length == 0) throw new IllegalStateException("产物是空的，拒绝写入（不会覆盖原文件）");
        java.io.OutputStream os = getContentResolver().openOutputStream(target, "wt");
        try { os.write(bytes); os.flush(); } finally { os.close(); }
        return SUB1 + "/" + SUB2 + "/" + fn;
    }

    void startSaveToFixed() {
        if (signOutBytes == null) { toast("还没有签名结果"); return; }
        if (savedTree() == null) {
            shell("先授权一次保存目录",
                    "系统不允许应用直接授权「下载」根目录，所以请进「下载 → 码仓」这一层，再点右下「使用此文件夹」。"
                            + "\n（没有「码仓」就点「新建文件夹」建一个）\n\n"
                            + "授权一次后，签名包固定存到：下载 / 码仓 / 私钥 / <原名>-signed.apk，"
                            + "「私钥」子目录由本应用自动创建。",
                    null, "去授权", 0, new Act() {
                        @Override public void run() { pickSaveTree(); }
                    }, "取消").show();
            return;
        }
        try {
            String where = saveToFixedDir();
            toast("✅ 已保存：" + where);
            shell("已存到固定目录", "文件位置：下载 / " + where
                            + "\n\n用系统文件管理器进「下载 → 码仓 → 私钥」点开即可安装；"
                            + "也可以回这里点「直接安装」。",
                    null, "知道了", 0, null, null).show();
        } catch (final Throwable e) {
            String m = String.valueOf(e.getMessage());
            if (m != null && (m.contains("Permission") || m.contains("permission") || m.contains("SecurityException"))) {
                prefs().edit().remove("saveTree").apply();
                errDialog("保存目录授权失效", "请重新授权一次保存目录。\n原始信息：" + m);
            } else {
                errDialog("保存失败", m + "\n可改用「另存为…（自己选目录）」");
            }
        }
    }

    String sizeText(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format(Locale.US, "%.1f KB", n / 1024.0);
        return String.format(Locale.US, "%.2f MB", n / 1048576.0);
    }

    // ============================================================
    // 页 6：导出与备份
    // ============================================================

    View buildBackupPage() {
        LinearLayout p = pageBox();

        LinearLayout c1 = card();
        c1.addView(sectionTitle("导出"));
        TextView d1 = tv("导出为 .keystore / .p12 文件，可直接给 apksigner、keytool 或 CI 使用。", 12, C_MUTED);
        d1.setLineSpacing(dp(4), 1f);
        c1.addView(d1);
        p.addView(c1, cardLp());

        p.addView(pill("📤 导出 .keystore 文件", true, new View.OnClickListener() {
            @Override public void onClick(View v) { doExport(); }
        }), blockLp());

        View g = new View(this);
        p.addView(g, new LinearLayout.LayoutParams(MATCH, dp(10)));

        p.addView(pill("👁 预览说明内容", false, new View.OnClickListener() {
            @Override public void onClick(View v) { previewNote(); }
        }), blockLp());

        p.addView(pill("📄 导出说明 .txt", false, new View.OnClickListener() {
            @Override public void onClick(View v) { doExportNote(); }
        }), blockLp());

        p.addView(pill("🗂 导出整包备份 .zip", false, new View.OnClickListener() {
            @Override public void onClick(View v) { doExportBundle(); }
        }), blockLp());

        TextView d3 = tv("整包 = keystore 明文 + 说明（含已发布包清单）。只在本机保存，别上云。", 11, C_MUTED);
        d3.setLineSpacing(dp(4), 1f);
        d3.setPadding(dp(6), dp(8), dp(6), 0);
        p.addView(d3);

        LinearLayout repo = card();
        repo.addView(sectionTitle("异地备份 · 加密存储"));
        TextView d2 = tv("仓库里是 AES-256 密文，口令不在仓库里。", 11, C_MUTED);
        d2.setPadding(0, 0, 0, dp(8));
        repo.addView(d2);
        final String url = "https://github.com/A-9420/macang-keys";
        repo.addView(kv("地址", url));
        repo.addView(linkBtn("📋 复制地址", new View.OnClickListener() {
            @Override public void onClick(View v) { copy(url); toast("已复制"); }
        }));
        p.addView(repo, cardLp());

        final String cmd = "openssl enc -d -aes-256-cbc -pbkdf2 -iter 400000 \\\n"
                + "  -in macang-release.keystore.enc \\\n"
                + "  -out macang-release.keystore \\\n"
                + "  -pass pass:解密口令";
        LinearLayout cm = card();
        cm.addView(sectionTitle("解密命令"));
        cm.addView(monoText(cmd));
        cm.addView(linkBtn("📋 复制命令", new View.OnClickListener() {
            @Override public void onClick(View v) { copy(cmd); toast("已复制"); }
        }));
        p.addView(cm, cardLp());

        TextView warn = tv("⚠️ 不要把 .keystore 明文和口令发到任何网盘、聊天工具或 CDN 链接。", 11, C_AMBER);
        warn.setPadding(dp(4), dp(8), dp(4), 0);
        warn.setLineSpacing(dp(3), 1f);
        p.addView(warn);

        return p;
    }

    // ============================================================
    // 页 6：关于
    // ============================================================

    String appVer() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    View buildAboutPage() {
        LinearLayout p = pageBox();

        LinearLayout c = card();
        c.addView(sectionTitle("码仓钥匙箱 v" + appVer()));
        TextView d = tv("自签名发布证书生成器。手写 DER 编码生成 X.509 v3 证书，"
                + "打包成标准 PKCS#12，产物可被 keytool 与 apksigner 直接识别。", 12, C_MUTED);
        d.setLineSpacing(dp(4), 1f);
        c.addView(d);
        p.addView(c, cardLp());

        LinearLayout s = card();
        s.addView(sectionTitle("安全声明"));
        s.addView(kv("网络权限", "无（未声明 INTERNET）"));
        s.addView(kv("数据位置", "本机私有目录"));
        s.addView(kv("口令加密", "AndroidKeyStore · AES-256-GCM"));
        s.addView(kv("第三方依赖", "无"));
        s.addView(kv("备份", "allowBackup=false，不进云备份"));
        p.addView(s, cardLp());

        LinearLayout t = card();
        t.addView(sectionTitle("引擎"));
        t.addView(kv("密钥", "RSA 2048 / 3072 / 4096"));
        t.addView(kv("摘要", "SHA-256 / SHA-384 with RSA"));
        t.addView(kv("证书", "X.509 v3 · 自签名 · CA:TRUE"));
        t.addView(kv("有效期", "最长 60 年"));
        t.addView(kv("容器", "PKCS#12"));
        p.addView(t, cardLp());

        // v3.8.28：本机状态自检——出问题时不用猜，一眼看完还能一键复制
        LinearLayout st = card();
        st.addView(sectionTitle("🩺 本机状态自检"));
        final StringBuilder diag = new StringBuilder("码仓钥匙箱 诊断\n版本 " + appVer() + "\n");
        // ① 签名密钥
        String keyLine;
        if (vault.hasKeystore()) {
            String fp = vault.meta("sha256", "");
            String shortFp = fp.length() >= 8
                    ? fp.substring(0, 2) + ":" + fp.substring(2, 4) + ":" + fp.substring(4, 6) + ":" + fp.substring(6, 8) : fp;
            keyLine = "✅ 签名密钥就位 · " + vault.alias() + " · " + vault.metaInt("bits", 0) + " 位 · " + shortFp;
        } else {
            keyLine = "⚠ 还没有签名密钥（去「我的密钥 → 生成新密钥」）";
        }
        st.addView(kv("签名密钥", keyLine));
        diag.append("签名密钥：").append(keyLine).append("\n");
        // ② 保存目录
        boolean treeOk2 = savedTree() != null && !saveTreeBroken;
        String dirLine = treeOk2 ? "✅ 已授权 下载/码仓/私钥"
                : (savedTree() != null ? "⚠ 授权已失效，需重新授权" : "⚠ 未授权（签完不会自动落盘）");
        st.addView(kv("保存目录", dirLine));
        diag.append("保存目录：").append(dirLine).append("\n");
        // ③ 安装未知应用
        boolean canInst = true;
        try { canInst = android.os.Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls(); }
        catch (Throwable ignored) { }
        String instLine = canInst ? "✅ 已允许" : "⚠ 未允许（装包会被系统拦下）";
        st.addView(kv("安装未知应用", instLine));
        diag.append("安装未知应用：").append(instLine).append("\n");
        // ④ 记录 / 日志 / 目录
        int recN = 0;
        for (String l : vault.meta("releases", "").split("\n")) if (l.trim().length() > 0) recN++;
        int logN = 0;
        for (String l : prefs().getString("signlog", "").split("\n")) if (l.trim().length() > 0) logN++;
        int instN = 0;
        for (String l : prefs().getString("installlog", "").split("\n")) if (l.trim().length() > 0) instN++;
        String cntLine = recN + " 条签名记录 · " + logN + " 条签名日志 · " + instN + " 条安装回执";
        st.addView(kv("本机数据", cntLine));
        diag.append("本机数据：").append(cntLine).append("\n");
        // ⑤ 目录实况
        String dirLive = "未授权，读不到";
        if (treeOk2) {
            try {
                int apkN2 = 0; long vol2 = 0;
                for (String[] oo2 : listOutFiles()) {
                    if (oo2[0].toLowerCase(Locale.US).endsWith(".apk")) apkN2++;
                    try { vol2 += Long.parseLong(oo2[1]); } catch (Throwable ignoredVol) { }
                }
                dirLive = apkN2 + " 个 APK · 合计 " + sizeText(vol2);
            } catch (Throwable ignoredLive) { dirLive = "读取异常"; }
        }
        st.addView(kv("私钥目录", dirLive));
        diag.append("私钥目录：").append(dirLive).append("\n");
        // v3.8.31：目录可写性实测——写一个 1 字节探针再删掉，别等签完才报错
        final boolean writeOk = outDirWritable();
        String wLine = writeOk ? "✅ 可写入（已实测）" : "⚠ 写不进去（授权失效或目录被锁）";
        st.addView(kv("目录可写", wLine));
        diag.append("目录可写：").append(wLine).append("\n");
        // v3.8.32：探针残留检查——写不进目录时探针可能留着，别在用户目录里堆垃圾
        boolean probeLeft = probeResidue();
        String pLine = probeLeft ? "⚠ 目录里有 .kv_write_probe 残留，点下面清理" : "✅ 没有残留";
        st.addView(kv("探针残留", pLine));
        diag.append("探针残留：").append(pLine).append("\n");
        if (probeLeft) {
            st.addView(pill("🧹 清理探针残留", false, new View.OnClickListener() {
                @Override public void onClick(View v) { clearProbe(); }
            }), blockLp());
        }
        // ⑥ 密钥容器
        String ksLine;
        try {
            ksLine = "保险箱 " + vault.entries().size() + " 条（其中密钥 " + vault.keystoreEntries().size() + " 把）";
        } catch (Throwable ignoredKs) { ksLine = "读取异常"; }
        st.addView(kv("保险箱", ksLine));
        diag.append("保险箱：").append(ksLine).append("\n");
        // v3.8.30：本包签名指纹 vs 内置发布指纹（壳按指纹派生解密密钥，对不上壳会拒绝启动）
        String selfLine;
        try {
            ApkMeta selfM = installedOf(getPackageName());
            String selfFp = selfM == null || selfM.cert == null ? "" : selfM.cert;
            boolean isOfficial = selfFp.equalsIgnoreCase("BC:5D:BB:76");
            selfLine = (isOfficial ? "✅ 与发布证书一致 " : "⚠ 与发布证书不同 ") + (selfFp.length() == 0 ? "读不到" : selfFp)
                    + "（发布 " + "BC:5D:BB:76" + "）";
        } catch (Throwable ignoredSelf) { selfLine = "读取异常"; }
        st.addView(kv("本包签名", selfLine));
        diag.append("本包签名：").append(selfLine).append("\n");
        // v3.8.30：本包 APK 的签名方案（v2/v3 签名块在不在）
        String schLine = signSchemeLine();
        st.addView(kv("签名方案", schLine));
        diag.append("签名方案：").append(schLine).append("\n");
        // v3.8.34：诊断里附最近 5 条安装回执 + 最近 3 条失败日志，一份文件说清现状
        StringBuilder recentSb = new StringBuilder();
        int ri2 = 0;
        for (String l : prefs().getString("installlog", "").split("\n")) {
            if (l.trim().length() == 0 || ri2 >= 5) break;
            String[] f = l.split("\\|", 5);
            if (f.length < 4) continue;
            long ts0 = 0;
            try { ts0 = Long.parseLong(f[0]); } catch (Throwable ignored0) { }
            recentSb.append("· ").append(timeFull(ts0)).append(" ")
                     .append("1".equals(f[3]) ? "装上" : "没装上").append(" ")
                     .append(f[2]).append(f.length > 4 && f[4].length() > 0 ? "（" + f[4] + "）" : "")
                     .append("\n");
            ri2++;
        }
        diag.append("最近安装回执：\n").append(recentSb.length() == 0 ? "（还没有）\n" : recentSb.toString());
        StringBuilder failSb = new StringBuilder();
        int rf = 0;
        for (String l : prefs().getString("signlog", "").split("\n")) {
            if (l.trim().length() == 0 || rf >= 3) break;
            String[] f = l.split("\\|", 6);
            if (f.length < 5 || !"0".equals(f[4])) continue;
            long ts0 = 0;
            try { ts0 = Long.parseLong(f[0]); } catch (Throwable ignored0) { }
            failSb.append("· ").append(timeFull(ts0)).append(" ").append(f[2]).append(" → ").append(f[3])
                  .append(f.length > 5 && f[5].length() > 0 ? "（" + f[5] + "）" : "").append("\n");
            rf++;
        }
        if (failSb.length() > 0) diag.append("最近签名失败：\n").append(failSb.toString());
        TextView recentTv = tv(recentSb.length() == 0 && failSb.length() == 0
                ? "（暂无回执与失败记录）"
                : "诊断里已附：最近 " + Math.max(ri2, 1) + " 条安装回执" + (rf > 0 ? " + " + rf + " 条签名失败" : ""),
                10, C_MUTED);
        recentTv.setPadding(0, dp(6), 0, 0);
        recentTv.setLineSpacing(dp(2), 1f);
        st.addView(recentTv);

        st.addView(pill("📋 复制诊断文本", false, new View.OnClickListener() {
            @Override public void onClick(View v) { copyText(diag.toString()); }
        }), blockLp());
        // v3.8.33：不只复制，还能落成 txt 文件，出问题直接把这个文件发出去
        st.addView(pill("💾 导出诊断 txt 到私钥目录", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (savedTree() == null) { toast("先授权保存目录，再导出"); return; }
                try {
                    String path = saveTextToFixed("诊断_" + stamp() + ".txt", "text/plain", diag.toString());
                    toast("已导出：" + path);
                } catch (Throwable e) { errDialog("导出失败", String.valueOf(e.getMessage())); }
            }
        }), blockLp());
        // v3.8.29：一键跑修复——按优先级找出第一个该修的东西并直接带过去
        st.addView(pill("🩺 一键跑修复", false, new View.OnClickListener() {
            @Override public void onClick(View v) { autoFix(); }
        }), blockLp());
        TextView fixNote = tv("修复顺序：缺密钥 → 未授权目录 → 未允许安装应用。只做跳转与拉起，不替你点确认。", 10, C_MUTED);
        fixNote.setPadding(0, dp(6), 0, 0);
        fixNote.setLineSpacing(dp(2), 1f);
        st.addView(fixNote);
        p.addView(st, cardLp());

        LinearLayout z = card();
        z.addView(sectionTitle("清除"));
        TextView dd = tv("删掉本机保存的密钥（含口令）。删了只能重新生成或从备份导入。", 12, C_MUTED);
        dd.setLineSpacing(dp(4), 1f);
        z.addView(dd);
        z.addView(linkDanger("🗑 清除本机密钥", new View.OnClickListener() {
            @Override public void onClick(View v) { confirmWipe(); }
        }));
        p.addView(z, cardLp());

        return p;
    }

    /** v3.8.32：目录里有没有探针残留 */
    boolean probeResidue() {
        Uri d2 = outDirUri();
        if (d2 == null) return false;
        try { return childFile(d2, ".kv_write_probe") != null; } catch (Throwable t) { return false; }
    }

    /** v3.8.32：清掉探针残留 */
    void clearProbe() {
        Uri d2 = outDirUri();
        if (d2 == null) { toast("读不到私钥目录"); return; }
        try {
            Uri f = childFile(d2, ".kv_write_probe");
            if (f == null) { toast("没有残留，目录很干净"); render(PAGE_ABOUT); return; }
            android.provider.DocumentsContract.deleteDocument(getContentResolver(), f);
            toast("已清理探针残留");
        } catch (Throwable t) { errDialog("清理失败", String.valueOf(t.getMessage())); }
        render(PAGE_ABOUT);
    }

    /** v3.8.31：实测私钥目录能不能写——建一个探针文件写 1 字节再删，返回是否成功 */
    boolean outDirWritable() {
        Uri d2 = outDirUri();
        if (d2 == null) return false;
        Uri probe = null;
        try {
            probe = childFile(d2, ".kv_write_probe");
            boolean existed = probe != null;
            if (existed) {
                try { android.provider.DocumentsContract.deleteDocument(getContentResolver(), probe); } catch (Throwable ignoredDel) { }
            }
            Uri created = android.provider.DocumentsContract.createDocument(getContentResolver(), d2,
                    "application/octet-stream", ".kv_write_probe");
            if (created == null) return false;
            java.io.OutputStream os = getContentResolver().openOutputStream(created);
            if (os == null) return false;
            os.write(1);
            os.close();
            android.provider.DocumentsContract.deleteDocument(getContentResolver(), created);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** v3.8.30：读本机 base.apk 的签名块，判断 v2/v3 方案在不在（壳与系统安装都依赖它） */
    String signSchemeLine() {
        java.io.FileInputStream is = null;
        try {
            String apk = getApplicationInfo().sourceDir;
            java.io.File f = new java.io.File(apk);
            long len = f.length();
            int tail = (int) Math.min(len, 2 * 1024 * 1024);
            is = new java.io.FileInputStream(f);
            is.skip(len - tail);
            byte[] buf = new byte[tail];
            int off = 0;
            while (off < tail) {
                int r = is.read(buf, off, tail - off);
                if (r <= 0) break;
                off += r;
            }
            byte[] magic = "APK Sig Block 42".getBytes("UTF-8");
            int mp = -1;
            for (int i = off - magic.length; i >= 0; i--) {
                boolean hitAll = true;
                for (int j = 0; j < magic.length; j++) if (buf[i + j] != magic[j]) { hitAll = false; break; }
                if (hitAll) { mp = i; break; }
            }
            if (mp < 0) return "⚠ 只有 v1（JAR 签名），没有 v2/v3 签名块";
            // 块尾：magic 前 8 字节是块总长（小端），块头再 8 字节同值
            // 块布局：[size(8)][pairs][size(8)][magic(16)]，块总长 = 8 + size
            long size2 = leU64(buf, mp - 8);
            int blockStart = (int) (mp + 8 - size2);
            boolean hasV2 = false, hasV3 = false;
            if (blockStart >= 0 && blockStart < mp) {
                int cur = blockStart + 8;
                int end = mp - 8;
                while (cur + 12 <= end) {
                    long pairLen = leU64(buf, cur);
                    if (pairLen < 4 || cur + 8 + pairLen > end) break;
                    long id = leU32(buf, cur + 8);
                    if (id == 0x7109871aL) hasV2 = true;
                    else if (id == 0xf05368c0L) hasV3 = true;
                    cur += 8 + (int) pairLen;
                }
            }
            if (hasV2 && hasV3) return "✅ v2 + v3 都在（Android 7.0+ 可装）";
            if (hasV3) return "✅ v3 在（v2 缺失，7.0+ 仍可装）";
            if (hasV2) return "✅ v2 在（v3 缺失，降级兼容尚可）";
            return "⚠ 签名块里没找到 v2/v3 记录";
        } catch (Throwable t) {
            return "读不到本包（" + t.getClass().getSimpleName() + "）";
        } finally {
            try { if (is != null) is.close(); } catch (Throwable ignoredClose) { }
        }
    }

    static long parseLongSafe(String v) {
        try { return Long.parseLong(v); } catch (Throwable t) { return 0L; }
    }

    static long leU64(byte[] b, int pos) {
        long v = 0;
        for (int i = 7; i >= 0; i--) v = (v << 8) | (b[pos + i] & 0xFFL);
        return v;
    }

    static long leU32(byte[] b, int pos) {
        long v = 0;
        for (int i = 3; i >= 0; i--) v = (v << 8) | (b[pos + i] & 0xFFL);
        return v;
    }

    /** v3.8.29：一键跑修复——找第一个卡点，直接把用户带到能修它的地方 */
    void autoFix() {
        // ① 没有签名密钥 → 去生成
        if (!vault.hasKeystore()) {
            toast("① 先得有钥匙：已带你去「生成新密钥」");
            render(PAGE_GEN);
            return;
        }
        // ② 保存目录没授权（或失效）→ 拉起目录授权
        if (savedTree() == null || saveTreeBroken) {
            toast("② 保存目录没授权：选「下载/码仓/私钥」→ 使用此文件夹");
            pickSaveTree();
            return;
        }
        // v3.8.30：授权记录还在、但目录真打不开（被移动/删除/权限被撤）→ 直接重授
        if (outDirUri() == null) {
            toast("② 授权还在但目录打不开，重新授权一次");
            pickSaveTree();
            return;
        }
        // v3.8.31：能打开但写不进去（探针实测失败）→ 也重授一次
        if (!outDirWritable()) {
            toast("② 目录能读不能写，重新授权一次（选 下载/码仓/私钥 → 使用此文件夹）");
            pickSaveTree();
            return;
        }
        // ③ 没允许安装未知应用 → 跳设置
        boolean canInst = true;
        try { canInst = android.os.Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls(); }
        catch (Throwable ignored) { }
        if (!canInst) {
            toast("③ 还差一步：把「允许安装未知应用」打开");
            try {
                Intent s2 = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                s2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(s2);
            } catch (Throwable e) { errDialog("打不开授权页", String.valueOf(e.getMessage())); }
            return;
        }
        toast("✅ 三项都正常，没东西要修；装不上就看「签名记录」里的安装回执");
    }

    void confirmWipe() {
        shell("确认清除？",
                "本机的密钥和口令会被删除。如果没做过备份，将无法找回，已发布的包以后也无法覆盖升级。",
                null, "仍然清除", 2, new Act() {
                    @Override public void run() {
                        vault.clearKeystore();
                        toast("已清除");
                        render(PAGE_KEY);
                    }
                }, "取消").show();
    }

    // ============================================================
    // 导入 / 导出
    // ============================================================

    void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        // 直接落在「下载」目录：keystore 不在媒体库里，从「最近」里根本翻不到
        try {
            Uri dl = android.provider.DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents", "primary:Download");
            i.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, dl);
        } catch (Throwable ignored) {
        }
        try { startActivityForResult(i, REQ_IMPORT); }
        catch (Throwable t) { errDialog("无法打开文件选择器", String.valueOf(t.getMessage())); }
    }

    void onImportPicked(Uri uri) {
        try {
            pendingImport = readAll(uri);
        } catch (final Throwable t) {
            errDialog("读取失败", String.valueOf(t.getMessage()));
            return;
        }
        final EditText pw = input("密钥库口令", "");
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        shell("导入 keystore", "文件 " + pendingImport.length + " B，请输入它的口令", pw,
                "导入", 0, new Act() {
                    @Override public void run() {
                        String pass = pw.getText().toString();
                        try {
                            X509Gen.Result r = X509Gen.inspect(pendingImport, pass, null);
                            r.pkcs12 = pendingImport;
                            r.password = pass;
                            archiveCurrentKey();
                            vault.writeKeystore(pendingImport);
                            vault.saveMeta(r);
                            pendingImport = null;
                            toast("✅ 已导入：" + r.alias + "，上一把已归档到保险箱");
                            render(PAGE_KEY);
                        } catch (final Throwable t) {
                            errDialog("导入失败", "口令可能不对，或文件不是 PKCS#12。\n\n" + t.getMessage());
                        }
                    }
                }, "取消").show();
    }

    void doExport() {
        final boolean cur = exportTarget == null;
        if (cur && !vault.hasKeystore()) { toast("本机还没有密钥"); return; }
        String alias = cur ? vault.alias() : entryAlias(exportTarget);
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, alias + "-release.keystore");
        try { startActivityForResult(i, REQ_EXPORT); }
        catch (Throwable t) { errDialog("无法打开保存界面", String.valueOf(t.getMessage())); }
    }

    void previewNote() {
        if (vault.meta("sha256", "").length() == 0) {
            errDialog("还没有密钥", "先生成或导入一把密钥，才有说明内容。");
            return;
        }
        final String txt = noteText();
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        TextView t = monoText(txt);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        t.setBackground(bg(0xFF0B0F14, dp(10), C_BORDER, dp(1)));
        sv.addView(t);
        sv.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(300)));
        shell("说明内容", "不用先保存，这里就是最终会导出的全文。", sv,
                "复制全文", 0, new Act() {
                    @Override public void run() {
                        copy(txt);
                        toast("已复制说明全文");
                    }
                }, "关闭").show();
    }

    void doExportBundle() {
        if (!vault.hasKeystore()) { toast("本机还没有密钥"); return; }
        String alias = exportTarget == null ? vault.alias() : entryAlias(exportTarget);
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, alias + "-备份.zip");
        try { startActivityForResult(i, REQ_BUNDLE); }
        catch (Throwable t) { errDialog("无法打开保存界面", String.valueOf(t.getMessage())); }
    }

    /** v3.2.0：keystore + 说明（含已发布包清单）打成一个 zip */
    byte[] buildBundleZip() throws Exception {
        String alias = exportTarget == null ? vault.alias() : entryAlias(exportTarget);
        byte[] ks = exportP12();
        String note = noteText();
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(bo);
        try {
            zo.putNextEntry(new java.util.zip.ZipEntry(alias + "-release.keystore"));
            zo.write(ks);
            zo.closeEntry();
            zo.putNextEntry(new java.util.zip.ZipEntry("证书说明.txt"));
            zo.write(note.getBytes("UTF-8"));
            zo.closeEntry();
        } finally {
            zo.close();
        }
        return bo.toByteArray();
    }

    void doExportNote() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TITLE, "证书说明.txt");
        try { startActivityForResult(i, REQ_NOTE); }
        catch (Throwable t) { errDialog("无法打开保存界面", String.valueOf(t.getMessage())); }
    }

    String entryAlias(String name) {
        String[] kp = vault.readKeystoreEntry(name);
        return kp == null ? "key" : kp[2];
    }

    byte[] exportP12() throws Exception {
        if (exportTarget == null) return vault.readKeystore();
        String[] kp = vault.readKeystoreEntry(exportTarget);
        if (kp == null) throw new IllegalStateException("这条条目已经不存在了");
        return Base64.decode(kp[0], Base64.NO_WRAP);
    }

    String noteText() {
        if (exportTarget == null) {
            String base = noteTextFor(vault.alias(), vault.meta("sigAlg", ""), vault.metaInt("bits", 0),
                    vault.meta("dn", ""), vault.meta("serial", ""),
                    vault.metaLong("notBefore", 0), vault.metaLong("notAfter", 0),
                    vault.meta("sha256", ""), vault.meta("sha1", ""), vault.metaInt("size", 0));
            return base + releaseInventory(vault.meta("sha256", ""));
        }
        if (false) {
            return noteTextFor(vault.alias(), vault.meta("sigAlg", ""), vault.metaInt("bits", 0),
                    vault.meta("dn", ""), vault.meta("serial", ""),
                    vault.metaLong("notBefore", 0), vault.metaLong("notAfter", 0),
                    vault.meta("sha256", ""), vault.meta("sha1", ""), vault.metaInt("size", 0));
        }
        String[] kp = vault.readKeystoreEntry(exportTarget);
        if (kp == null) return "这条条目已经不存在了。";
        X509Gen.Result r = inspectEntry(exportTarget, kp);
        if (r == null) {
            return noteTextFor(kp[2], "", 0, kp[4], "", 0, 0, kp[3], "", 0);
        }
        return noteTextFor(kp[2], r.sigAlg, r.bits, kp[4], r.serialHex(),
                r.notBefore, r.notAfter, r.fingerprintSha256(), r.fingerprintSha1(),
                r.pkcs12 == null ? 0 : r.pkcs12.length) + releaseInventory(kp[3]);
    }

    String noteTextFor(String alias, String alg, int bits, String dn, String serial,
                       long nb, long na, String sha256, String sha1, int size) {
        StringBuilder sb = new StringBuilder();
        sb.append("码仓 发布签名证书 · 说明\n");
        sb.append("================================\n\n");
        sb.append("别名      : ").append(alias).append("\n");
        sb.append("算法      : ").append(alg.length() > 0 ? alg : "—")
                .append(" · RSA ").append(bits).append(" 位\n");
        sb.append("主体 DN   : ").append(dn).append("\n");
        sb.append("序列号    : ").append(serial.length() > 0 ? serial : "—").append("\n");
        sb.append("有效期    : ").append(fmtDate(nb)).append(" → ").append(fmtDate(na)).append("\n");
        sb.append("SHA-256   : ").append(sha256).append("\n");
        sb.append("SHA-1     : ").append(sha1.length() > 0 ? sha1 : "—").append("\n");
        sb.append("文件大小  : ").append(size).append(" B (PKCS#12)\n\n");
        sb.append("重要\n");
        sb.append("  1. 口令不写在本文件里，单独保管。\n");
        sb.append("  2. 本密钥丢失，已安装的包将无法覆盖升级（只能换签名 + 卸载重装）。\n");
        sb.append("  3. 不要上传到网盘、仓库或聊天工具。\n\n");
        sb.append("签名命令\n");
        sb.append("  apksigner sign --ks ").append(alias).append("-release.keystore \\\n");
        sb.append("    --ks-pass pass:口令 --key-pass pass:口令 \\\n");
        sb.append("    --ks-key-alias ").append(alias).append(" --out out.apk unsigned.apk\n");
        return sb.toString();
    }

    /** v3.1.0：把「已发布的包」一起写进导出说明，备份出去就是完整档案 */
    String releaseInventory(String keySha) {
        List<String> rel = releaseRecords(keySha);
        StringBuilder sb = new StringBuilder();
        sb.append("\n已发布的包（").append(rel.size()).append(" 个）\n");
        sb.append("--------------------------------\n");
        if (rel.isEmpty()) {
            sb.append("  （还没有登记）\n");
            return sb.toString();
        }
        for (String line : rel) {
            String[] f = line.split("\\|", 6);
            if (f.length < 4) continue;
            long sz = 0, t = 0;
            try { sz = Long.parseLong(f[2].length() > 0 ? f[2] : "0"); } catch (Throwable ignored) { }
            try { t = Long.parseLong(f.length > 4 && f[4].length() > 0 ? f[4] : "0"); } catch (Throwable ignored) { }
            sb.append("  ").append(f[1]).append("\n");
            sb.append("    大小   : ").append(fmtSize(sz)).append("\n");
            sb.append("    登记   : ").append(fmtDate(t)).append("\n");
            sb.append("    SHA-256: ").append(f[3].length() > 0 ? f[3] : "（未记录）").append("\n");
            if (f.length > 5 && f[5].length() > 0) sb.append("    下载   : ").append(f[5]).append("\n");
            sb.append("\n");
        }
        return sb.toString();
    }

    byte[] readAll(Uri uri) throws Exception {
        InputStream is = getContentResolver().openInputStream(uri);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            bo.flush();
        } finally {
            try { is.close(); } catch (Throwable ignored) {}
        }
        return bo.toByteArray();
    }

    void writeAll(Uri uri, byte[] data) throws Exception {
        OutputStream os = getContentResolver().openOutputStream(uri);
        try {
            os.write(data);
            os.flush();
        } finally {
            os.close();
        }
    }

    /** v3.8.0：按真实文件写盘（安装签名包用） */
    void writeAll(File f, byte[] data) throws Exception {
        if (f.getParentFile() != null && !f.getParentFile().exists()) f.getParentFile().mkdirs();
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(data);
            fos.flush();
        } finally {
            fos.close();
        }
    }

    File copyUriToCache(Uri uri, String name) throws Exception {
        File f = new File(getCacheDir(), name);
        byte[] all = readAll(uri);
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(all);
        } finally {
            fos.close();
        }
        return f;
    }

    // ============================================================
    // 通用 UI 组件
    // ============================================================

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP  = ViewGroup.LayoutParams.WRAP_CONTENT;

    int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    TextView tv(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** 等宽字体对部分汉字（如「口」）会画成豆腐块，含中文时退回普通字体 */
    void applyMono(TextView t, String s) {
        boolean asciiOnly = true;
        for (int i = 0; s != null && i < s.length(); i++) {
            if (s.charAt(i) > 127) { asciiOnly = false; break; }
        }
        t.setTypeface(asciiOnly ? Typeface.MONOSPACE : Typeface.SANS_SERIF);
    }

    TextView monoText(String s) {
        TextView t = tv(s, 12, C_GREEN_LT);
        applyMono(t, s);
        t.setLineSpacing(dp(4), 1f);
        t.setTextIsSelectable(true);
        return t;
    }

    GradientDrawable bg(int fill, int radius, int stroke, int strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(bg(C_CARD, dp(14), C_BORDER, dp(1)));
        return c;
    }

    LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(12);
        return lp;
    }

    LinearLayout.LayoutParams blockLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, dp(46));
        return lp;
    }

    TextView sectionTitle(String s) {
        TextView t = tv(s, 12, C_MUTED);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.04f);
        t.setPadding(0, 0, 0, dp(8));
        return t;
    }

    TextView label(String s) {
        TextView t = tv(s, 12, C_MUTED);
        t.setPadding(dp(2), dp(10), 0, dp(5));
        return t;
    }

    TextView kv(String k, String v) {
        LinearLayout row = new LinearLayout(this);
        TextView t = tv(k + "：" + v, 12, C_TEXT);
        t.setLineSpacing(dp(3), 1f);
        t.setTextIsSelectable(true);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    TextView pill(String text, boolean primary, View.OnClickListener l) {
        TextView t = tv(text, 14, primary ? 0xFFFFFFFF : C_TEXT);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        if (primary) {
            t.setBackground(new RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33FFFFFF),
                    bg(C_GREEN, dp(23), C_GREEN, 0),
                    null));
        } else {
            t.setBackground(new RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x22FFFFFF),
                    bg(C_CARD2, dp(23), C_BORDER, dp(1)),
                    null));
        }
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    /** 危险动作：红字 + 红描边，和绿色主按钮、灰色次按钮一起构成三档 */
    TextView pillDanger(String text, View.OnClickListener l) {
        TextView t = tv(text, 14, C_RED);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setBackground(new RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33DA3633),
                bg(C_CARD2, dp(23), C_RED, dp(1)),
                null));
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    /** v3.8.29：琥珀色胶囊——「上次没装上」这类需要留意但不算危险的动作 */
    TextView pillAmber(String text, View.OnClickListener l) {
        TextView t = tv(text, 14, C_AMBER);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setBackground(new RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33D29922),
                bg(C_CARD2, dp(23), C_AMBER, dp(1)),
                null));
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    TextView linkBtn(String text, View.OnClickListener l) {
        TextView t = tv(text, 12, C_GREEN_LT);
        t.setPadding(0, dp(8), 0, dp(2));
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    /** 卡片内的危险文字动作：红字，和详情页的红色胶囊同语义 */
    TextView linkDanger(String text, View.OnClickListener l) {
        TextView t = tv(text, 12, C_RED);
        t.setPadding(0, dp(8), 0, dp(2));
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    TextView chip(String text, boolean on, View.OnClickListener l) {
        TextView t = tv(text, 13, on ? 0xFFFFFFFF : C_MUTED);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        styleChip(t, on);
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    void styleChip(TextView t, boolean on) {
        if (on) {
            t.setBackground(bg(C_GREEN, dp(19), C_GREEN_LT, dp(1)));
            t.setTextColor(0xFFFFFFFF);
        } else {
            t.setBackground(bg(C_CARD2, dp(19), C_BORDER, dp(1)));
            t.setTextColor(C_MUTED);
        }
    }

    LinearLayout.LayoutParams chipLp() {
        return new LinearLayout.LayoutParams(0, dp(38), 1f);
    }

    LinearLayout.LayoutParams chipGap() {
        return new LinearLayout.LayoutParams(dp(8), dp(38));
    }

    EditText input(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setTextSize(13);
        e.setTextColor(C_TEXT);
        e.setHintTextColor(0xFF6E7681);
        e.setSingleLine(true);
        e.setPadding(dp(14), dp(11), dp(14), dp(11));
        e.setBackground(bg(0xFF0B0F14, dp(10), C_BORDER, dp(1)));
        return e;
    }

    LinearLayout.LayoutParams inputLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(4);
        return lp;
    }


    View hairline() {
        View v = new View(this);
        v.setBackgroundColor(C_BORDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(1)));
        return v;
    }

    // ============================================================
    // 弹窗体系：自绘，跟随 App 的深色圆角语言
    // ============================================================

    interface Act { void run(); }

    /** 弹窗按钮：0=主色绿 1=普通描边 2=危险红 */
    TextView dlgBtn(String text, int style, final Dialog d, final Act act) {
        int fill = style == 2 ? C_RED : (style == 0 ? C_GREEN : C_CARD);
        int stroke = style == 1 ? C_BORDER : fill;
        int strokeW = style == 1 ? dp(1) : 0;
        TextView t = tv(text, 14, style == 1 ? C_TEXT : 0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF),
                bg(fill, dp(22), stroke, strokeW), null));
        t.setClickable(true);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (d != null) d.dismiss();
                if (act != null) act.run();
            }
        });
        return t;
    }

    /**
     * 统一弹窗。okText==null 时不出按钮行（点外部关闭）。
     */
    Dialog shell(String title, String msg, View body,
                 String okText, int okStyle, final Act onOk, String cancelText) {
        LinearLayout cardBox = new LinearLayout(this);
        cardBox.setOrientation(LinearLayout.VERTICAL);
        cardBox.setPadding(dp(20), dp(20), dp(20), dp(18));
        cardBox.setBackground(bg(C_CARD2, dp(18), C_BORDER, dp(1)));
        cardBox.setClickable(true);

        if (title != null && title.length() > 0) {
            TextView t = tv(title, 16, C_TEXT);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            cardBox.addView(t);
        }
        if (msg != null && msg.length() > 0) {
            TextView m = tv(msg, 12, C_MUTED);
            m.setLineSpacing(dp(4), 1f);
            m.setPadding(0, dp(9), 0, 0);
            cardBox.addView(m);
        }
        if (body != null) {
            LinearLayout bw = new LinearLayout(this);
            bw.setOrientation(LinearLayout.VERTICAL);
            bw.setPadding(0, dp(14), 0, 0);
            bw.addView(body, new LinearLayout.LayoutParams(MATCH, WRAP));
            cardBox.addView(bw);
        }

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        if (okText != null) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(16), 0, 0);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(46), 1f);
            if (cancelText != null) {
                row.addView(dlgBtn(cancelText, 1, d, null), blp);
                View gap = new View(this);
                row.addView(gap, new LinearLayout.LayoutParams(dp(10), dp(46)));
            }
            row.addView(dlgBtn(okText, okStyle, d, onOk), blp);
            cardBox.addView(row);
        }

        int width = (int) (getResources().getDisplayMetrics().widthPixels - dp(48));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(0xAA000000);
        wrap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(width, WRAP, Gravity.CENTER);
        wrap.addView(cardBox, clp);

        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            w.setLayout(MATCH, MATCH);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        return d;
    }

    /** 列表选择弹窗 */
    Dialog listDialog(String title, String msg, String[] items, final int[] picked, final Act after) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(13), dp(14), dp(13));
            row.setBackground(bg(C_CARD, dp(12), C_BORDER, dp(1)));
            TextView nm = tv(items[i], 13, C_TEXT);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            row.addView(nm, new LinearLayout.LayoutParams(0, WRAP, 1f));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    picked[0] = idx;
                    if (holder[0] != null) holder[0].dismiss();
                    if (after != null) after.run();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            if (i > 0) lp.topMargin = dp(7);
            body.addView(row, lp);
        }
        Dialog d = shell(title, msg, body, null, 0, null, null);
        holder[0] = d;
        return d;
    }

    Dialog busyDialog(String msg) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        TextView t = tv(msg, 13, C_TEXT);
        t.setLineSpacing(dp(4), 1f);
        t.setGravity(Gravity.CENTER);
        b.addView(t);
        Dialog d = shell(null, null, b, null, 0, null, null);
        d.setCancelable(false);
        return d;
    }

    void errDialog(String title, String msg) {
        shell(title, msg, null, "知道了", 0, null, null).show();
    }

    void toast(final String s) {
        runOnUiThread(new Runnable() {
            @Override public void run() { showToast(s); }
        });
    }

    void showToast(String s) {
        if (root == null) return;
        if (toastRef != null) {
            try { root.removeView(toastRef); } catch (Throwable ignored) { }
            toastRef = null;
        }
        TextView t = tv(s, 12, C_TEXT);
        t.setLineSpacing(dp(3), 1f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(bg(0xF51A2029, dp(20), C_BORDER, dp(1)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(WRAP, WRAP,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = dp(96);
        lp.leftMargin = dp(36);
        lp.rightMargin = dp(36);
        root.addView(t, lp);
        toastRef = t;
        t.setAlpha(0f);
        t.animate().alpha(1f).setDuration(130).start();
        final View vv = t;
        t.postDelayed(new Runnable() {
            @Override public void run() {
                vv.animate().alpha(0f).setDuration(200).withEndAction(new Runnable() {
                    @Override public void run() {
                        try { root.removeView(vv); } catch (Throwable ignored) { }
                        if (toastRef == vv) toastRef = null;
                    }
                }).start();
            }
        }, 1700);
    }

    void copy(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData cd = ClipData.newPlainText("keyvault", s);
            // 标记成敏感内容：Android 13+ 不弹「打开链接」之类的预览浮层，也不进剪贴板历史
            if (Build.VERSION.SDK_INT >= 33) {
                PersistableBundle pb = new PersistableBundle();
                pb.putBoolean("android.content.extra.IS_SENSITIVE", true);
                cd.getDescription().setExtras(pb);
            }
            cm.setPrimaryClip(cd);
        } catch (Throwable ignored) {
        }
    }

    String fmtDate(long ms) {
        if (ms <= 0) return "—";
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
        return f.format(new Date(ms));
    }
}
