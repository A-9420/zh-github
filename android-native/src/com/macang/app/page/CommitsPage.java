package com.macang.app.page;

import android.content.Context;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.macang.app.NativeActivity;
import com.macang.app.core.Json;
import com.macang.app.net.GhApi;
import com.macang.app.ui.GroupCard;
import com.macang.app.ui.RowItem;
import com.macang.app.ui.Ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 仓库提交列表（原生，v6.12.1）：GET /repos/{full}/commits。
 * 每条给短 sha、首行 message、作者、日期；点一条进原生 CommitPage 看增删统计。
 *
 * v6.12.9：补分页（原来只有最近 30 条，滚到底也没路）+ 支持「只看某个文件的提交历史」
 * （/commits?path=...，从文件预览页进来）。按 sha 去重，到底明说。
 */
public class CommitsPage extends Page {

    private final String full;
    private final String path;          // 空 = 整仓；非空 = 只看这个路径的提交历史
    private List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
    private final Set<String> seen = new HashSet<String>();
    private int page = 1;
    private boolean more = true;
    private boolean busy = false, loadingMore = false;
    private String err = "";
    // v6.12.14：按作者筛（接口 ?author= 下发过滤，不是本地筛，翻页结果也是对的）
    private String author = "";
    private android.widget.EditText authorE;

    public CommitsPage(NativeActivity h, String full) {
        this(h, full, "");
    }

    /** v6.12.9：带路径的构造（文件提交历史） */
    public CommitsPage(NativeActivity h, String full, String path) {
        super(h);
        this.full = full;
        this.path = path == null ? "" : path.replaceAll("^/+", "");
    }

    public String title() { return path.length() > 0 ? "文件历史" : "提交"; }

    public String subtitle() { return path.length() > 0 ? full + " / " + path : full; }

    public String path() {
        return path.length() > 0 ? "#/ghx/repo/" + full + "/commits/" + path : "#/ghx/repo/" + full + "/commits";
    }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) { autoLoadReset(); reset(); }
    }

    private void reset() {
        items.clear();
        seen.clear();
        page = 1;
        more = true;
        err = "";
        load();
    }

    public View build() {
        Context c = host;
        final ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        TextView tip = Ui.label(c, th, busy && items.isEmpty() ? "正在取提交…" : (err.length() > 0 ? err
                : (items.size() == 0 ? (path.length() > 0 ? "这个文件还没有提交记录" : "这个仓库还没有提交")
                : (author.length() > 0 ? "@" + author + " 的提交 " : "") + items.size() + " 条（第 " + page
                        + " 页已取）· 点一条看改了什么")));
        tip.setTextColor(err.length() > 0 ? th.danger() : th.sub());
        col.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (path.length() > 0) {
            RowItem pr = new RowItem(c);
            pr.set("", "只看这个文件的提交", path);
            pr.setIcon("code");
            pr.arrow = false;
            GroupCard pg0 = new GroupCard(c);
            pg0.title("", -1, false, false);
            pg0.head.setVisibility(View.GONE);
            pg0.add(pr);
            LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(-1, -2);
            lp0.topMargin = Ui.dpi(c, 8);
            col.addView(pg0, lp0);
        }

        if (path.length() == 0) {
            GroupCard ag = new GroupCard(c);
            ag.title("按作者筛", -1, false, false);
            ag.head.setVisibility(View.GONE);
            LinearLayout arow = new LinearLayout(c);
            arow.setOrientation(LinearLayout.HORIZONTAL);
            authorE = Ui.edit(c, th, "GitHub 用户名（或提交邮箱）");
            authorE.setText(author);
            arow.addView(authorE, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView go = Ui.button(c, th, "筛");
            go.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    author = authorE.getText().toString().trim().replaceAll("^@", "");
                    reset();
                }
            });
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(Ui.dpi(c, 56), -2);
            glp.leftMargin = Ui.dpi(c, 6);
            arow.addView(go, glp);
            ag.body.addView(arow, new LinearLayout.LayoutParams(-1, -2));
            if (author.length() > 0) {
                RowItem cur = new RowItem(c);
                cur.set("", "正在只看 @" + author, "点「清除」回到全仓提交");
                cur.setIcon("user");
                cur.right = "清除";
                cur.divider = false;
                cur.subLines(1);
                cur.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) { author = ""; reset(); }
                };
                ag.add(cur);
            }
            LinearLayout.LayoutParams al0 = new LinearLayout.LayoutParams(-1, -2);
            al0.topMargin = Ui.dpi(c, 8);
            col.addView(ag, al0);
        }

        if (items.size() > 0) {
            col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
            GroupCard g = new GroupCard(c);
            g.title(path.length() > 0 ? "文件提交" : "提交", items.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : items) {
                String sha = Json.str(m, "sha");
                Map<String, Object> cm = Json.obj(m.get("commit"));
                Map<String, Object> au = Json.obj(cm.get("author"));
                Map<String, Object> gh = Json.obj(m.get("author"));
                String msg = Json.str(cm, "message");
                int nl = msg.indexOf('\n');
                String first = nl >= 0 ? msg.substring(0, nl) : msg;
                String who = Json.str(gh, "login");
                if (who.length() == 0) who = Json.str(au, "name");
                String date = Json.str(au, "date");
                RowItem r = new RowItem(c);
                r.set("", (first.length() > 0 ? first : "（无提交信息）"),
                        (sha.length() >= 7 ? sha.substring(0, 7) : sha) + "　·　" + who
                                + (date.length() >= 10 ? "　·　" + date.substring(0, 10) : ""));
                r.subLines(2);
                r.setIcon("commit");
                r.right = "看";
                final String shaFull = sha;
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (shaFull.length() == 0) return;
                        host.open(new CommitPage(host, full, shaFull), false);   // v6.12.2：改动统计原生
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        // 续页行
        col.addView(GroupCard.spacer(c, 10), new LinearLayout.LayoutParams(1, Ui.dpi(c, 10)));
        GroupCard pg = new GroupCard(c);
        pg.title("", -1, false, false);
        pg.head.setVisibility(View.GONE);
        RowItem moreRow = new RowItem(c);
        moreRow.setIcon("refresh");
        if (loadingMore) {
            moreRow.set("", "正在取下一页…", "第 " + (page + 1) + " 页");
            moreRow.right = "取中";
        } else if (!more) {
            moreRow.set("", "已经到底了", "共 " + items.size() + " 条提交");
            moreRow.right = "完";
            moreRow.arrow = false;
        } else {
            moreRow.set("", "加载下一页", "滚到底自动加载 · 也可点这里");
            moreRow.right = "下一页";
            moreRow.onRow = new RowItem.OnRow() {
                public void onRow(RowItem it) { loadMore(); }
            };
        }
        pg.add(moreRow);
        col.addView(pg, new LinearLayout.LayoutParams(-1, -2));

        if (items.isEmpty() && !busy && autoLoad("b1")) load();

        sv.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
            public void onScrollChanged() {
                if (!more || loadingMore || busy) return;
                View ch = sv.getChildCount() > 0 ? sv.getChildAt(0) : null;
                if (ch == null) return;
                if (ch.getHeight() <= sv.getHeight() + Ui.dpi(host, 8)) return;
                if (sv.getScrollY() + sv.getHeight() >= ch.getHeight() - Ui.dpi(host, 240)) loadMore();
            }
        });
        return sv;
    }

    private GhApi.ListCb cbFor(final boolean append, final int want) {
        return new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                busy = false;
                loadingMore = false;
                if (append) {
                    int add = 0;
                    for (Map<String, Object> m : list) {
                        String sha = Json.str(m, "sha");
                        if (sha.length() == 0 || seen.contains(sha)) continue;
                        seen.add(sha);
                        items.add(m);
                        add++;
                    }
                    page = want;
                    more = list.size() >= 30;
                    if (add == 0 && !more) host.toast("已经到底了");
                } else {
                    items = list;
                    seen.clear();
                    for (Map<String, Object> m : list) seen.add(Json.str(m, "sha"));
                    more = list.size() >= 30;
                }
                host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                loadingMore = false;
                err = "取提交失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        };
    }

    private void load() {
        if (busy) return;
        busy = true;
        err = "";
        if (path.length() > 0) GhApi.commitsOfPath(full, path, page, cbFor(false, page));
        else if (author.length() > 0) GhApi.commitsByAuthor(full, author, page, cbFor(false, page));
        else GhApi.commitsPaged(full, page, cbFor(false, page));
    }

    private void loadMore() {
        if (loadingMore || busy || !more) return;
        loadingMore = true;
        final int want = page + 1;
        host.rebuild();
        if (path.length() > 0) GhApi.commitsOfPath(full, path, want, cbFor(true, want));
        else if (author.length() > 0) GhApi.commitsByAuthor(full, author, want, cbFor(true, want));
        else GhApi.commitsPaged(full, want, cbFor(true, want));
    }
}
