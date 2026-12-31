package com.macang.app.page;

import android.view.View;

import com.macang.app.NativeActivity;
import com.macang.app.core.Store;
import com.macang.app.core.Theme;

/** 页面基类：内容 View + 顶栏配置 + 动作。 */
public abstract class Page {

    protected final NativeActivity host;
    protected final Theme th;
    protected final Store st;
    protected final Store store;      // st 的别名（页面内统一用 store）
    public Object tag;

    public Page(NativeActivity h) {
        host = h;
        th = h.theme();
        st = h.store();
        store = st;
    }

    /** 内容区 View（页面自己决定是否套 ScrollView） */
    public abstract View build();

    public abstract String title();

    public String subtitle() { return ""; }

    /** 是否显示返回箭头（同级 tab 根页必须 false） */
    public boolean showBack() { return true; }

    public String[] actions() { return new String[0]; }

    public void onAction(String key) { }

    /** 成为栈顶时调用（用于刷新/订阅） */
    public void onShown() { }

    /** 被覆盖或弹出时调用 */
    public void onHidden() { }

    /** 是否吃掉返回键（返回 true 表示已处理） */
    public boolean onBack() { return false; }

    /** 系统文件选择等 onActivityResult 结果，默认不处理；需要的页面覆写 */
    public void onActivityResult(int req, int res, android.content.Intent data) { }

    /** 同级 tab 根页：不显示返回箭头、底栏常驻 */
    public boolean tabRoot = false;

    public void setTabRoot(boolean b) { tabRoot = b; }

    public boolean isTabRoot() { return tabRoot; }

    /**
     * v6.12.3：本页的可恢复 hash（如 "#/ghx/repo/a/b/pulls"）。空串表示「不需要记」。
     * 宿主在每次切页后记下栈顶这条，下次启动直接回到原位（杀进程、被系统回收后一样有效）。
     */
    public String path() { return ""; }
}
