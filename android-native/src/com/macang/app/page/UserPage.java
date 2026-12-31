package com.macang.app.page;

import android.content.Context;
import android.view.View;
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
import java.util.List;
import java.util.Map;

/**
 * 用户主页（原生，v6.12.1）。
 * v6.12.0 的搜索用户档只把主页丢给网页版；这里先给原生资料卡（头像名 / bio / 仓库数 / 关注数），
 * 再把他的公开仓库列出来点进原生仓库页。贡献图与时间线仍留网页版（需要 SVG 与聚合）。
 */
public class UserPage extends Page {

    private final String login;
    private Map<String, Object> u;
    private List<Map<String, Object>> repos = new ArrayList<Map<String, Object>>();
    private boolean busy = false, reposBusy = false;
    // v6.12.5：关注状态
    private boolean following = false, followKnown = false, followBusy = false;
    private String err = "";

    public UserPage(NativeActivity h, String login) {
        super(h);
        this.login = login == null ? "" : login;
    }

    public String title() { return login.length() > 0 ? login : "用户"; }

    public String subtitle() { return Json.str(u, "name"); }

    public String path() { return "#/ghx/user/" + login; }

    public String[] actions() { return new String[]{"refresh", "theme"}; }

    public void onAction(String key) {
        if ("refresh".equals(key)) {
            autoLoadReset(); u = null; repos.clear(); err = ""; host.rebuild(); }
    }

    public View build() {
        Context c = host;
        ScrollView sv = Ui.scroll(c);
        sv.setBackgroundColor(th.bg());
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dpi(c, 12), Ui.dpi(c, 10), Ui.dpi(c, 12), Ui.dpi(c, 24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));

        if (err.length() > 0) {
            TextView e = Ui.label(c, th, err);
            e.setTextColor(th.danger());
            col.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }

        GroupCard info = new GroupCard(c);
        info.title("", -1, false, false);
        info.head.setVisibility(View.GONE);
        String name = Json.str(u, "name");
        String bio = Json.str(u, "bio");
        String company = Json.str(u, "company");
        String loc = Json.str(u, "location");
        RowItem who = new RowItem(c);
        who.set("", "@" + login, (name.length() > 0 ? name : "（未填姓名）")
                + (bio.length() > 0 ? "\n" + bio : ""));
        who.setIcon("user");
        who.arrow = false;
        who.subLines(3);
        info.add(who);

        RowItem cnt = new RowItem(c);
        cnt.set("", "规模", "公开仓库 " + Json.i(u, "public_repos", 0)
                + "　·　关注者 " + Json.i(u, "followers", 0)
                + "　·　正在关注 " + Json.i(u, "following", 0));
        cnt.setIcon("book");
        cnt.arrow = false;
        cnt.subLines(2);
        info.add(cnt);

        if (company.length() > 0 || loc.length() > 0) {
            RowItem cl = new RowItem(c);
            cl.set("", "归属", (company.length() > 0 ? "🏢 " + company : "")
                    + (company.length() > 0 && loc.length() > 0 ? "　·　" : "")
                    + (loc.length() > 0 ? "📍 " + loc : ""));
            cl.setIcon("org");
            cl.arrow = false;
            cl.subLines(2);
            info.add(cl);
        }
        col.addView(info, new LinearLayout.LayoutParams(-1, -2));

        col.addView(GroupCard.spacer(c, 14), new LinearLayout.LayoutParams(1, Ui.dpi(c, 14)));
        GroupCard acts = new GroupCard(c);
        acts.title("", -1, false, false);
        acts.head.setVisibility(View.GONE);
        RowItem web = new RowItem(c);
        web.set("", "看全部动态", "公开事件时间线（推送 / 星标 / 复刻 / 发布），行直达仓库");
        web.setIcon("activity");
        web.right = "动态";
        web.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new UserActivityPage(host, login), false); }
        };
        acts.add(web);

        RowItem ev = new RowItem(c);            // v6.12.2：最近动态原生（推送/点星/建仓/发版/提问题）
        ev.set("", "最近动态", "推送、点星、建仓、发版、提问题");
        ev.setIcon("bolt");
        ev.right = "查看";
        ev.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new EventsPage(host, login), false); }
        };
        acts.add(ev);

        // v6.12.6：关注的人 / 粉丝 列表原生化
        RowItem fg1 = new RowItem(c);
        fg1.set("", "关注的人", "他关注了谁（原生列表）");
        fg1.setIcon("user");
        fg1.right = "列出";
        fg1.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new FollowPage(host, login, FollowPage.MODE_FOLLOWING), false); }
        };
        acts.add(fg1);

        RowItem fg2 = new RowItem(c);
        fg2.set("", "粉丝", "谁关注他（原生列表）");
        fg2.setIcon("org");
        fg2.right = "列出";
        fg2.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { host.open(new FollowPage(host, login, FollowPage.MODE_FOLLOWERS), false); }
        };
        acts.add(fg2);

        // v6.12.5：关注 / 取关原生化（GET /user/following/{login} 判状态，204=已关注 404=未关注）
        RowItem fo = new RowItem(c);
        fo.set("", followKnown ? (following ? "取消关注他" : "关注他")
                        : "关注 / 取消关注",
                followKnown ? (following ? "已在你的关注列表里" : "你还没关注他")
                        : "正在读关注状态…");
        fo.setIcon("user");
        fo.right = followKnown ? (following ? "已关注" : "未关注") : "";
        fo.onRow = new RowItem.OnRow() {
            public void onRow(RowItem it) { toggleFollow(); }
        };
        acts.add(fo);
        col.addView(acts, new LinearLayout.LayoutParams(-1, -2));

        if (!followKnown && !followBusy && autoLoad("follow")) loadFollow();

        TextView rt = Ui.label(c, th, reposBusy && repos.isEmpty() ? "正在取他的仓库…"
                : (repos.isEmpty() ? "（没有公开仓库）" : "公开仓库 " + repos.size() + " 个"));
        rt.setTextColor(th.sub());
        rt.setPadding(0, Ui.dpi(c, 14), 0, Ui.dpi(c, 6));
        col.addView(rt, new LinearLayout.LayoutParams(-1, -2));

        if (!repos.isEmpty()) {
            GroupCard g = new GroupCard(c);
            g.title("公开仓库", repos.size(), false, true);
            g.head.setVisibility(View.GONE);
            for (final Map<String, Object> m : repos) {
                final GhApi.Repo rp = GhApi.repoOf(m);
                RowItem r = new RowItem(c);
                String desc = rp.desc == null || rp.desc.length() == 0 ? "（无简介）" : rp.desc;
                r.set("", rp.full.length() > 0 ? rp.full : rp.name, desc + "\n★" + Ui.num(rp.stars)
                        + (rp.lang.length() > 0 ? "　·　" + rp.lang : "")
                        + (rp.archived ? "　·　已归档" : ""));
                r.subLines(2);
                r.setIcon(rp.archived ? "archive" : (rp.fork ? "fork" : "book"));
                r.onRow = new RowItem.OnRow() {
                    public void onRow(RowItem it) {
                        if (rp.full.length() == 0) return;
                        host.open(new RepoPage(host, rp.full), false);
                    }
                };
                g.add(r);
            }
            col.addView(g, new LinearLayout.LayoutParams(-1, -2));
        }

        if (u == null && !busy && autoLoad("user")) loadUser();
        if (repos.isEmpty() && !reposBusy && autoLoad("repos")) loadRepos();
        return sv;
    }

    private void loadUser() {
        busy = true;
        GhApi.user(login, new GhApi.ObjCb() {
            public void ok(Map<String, Object> item, boolean fromCache) {
                busy = false;
                u = item;
                if (!fromCache) host.rebuild();
            }

            public void fail(int code, String msg) {
                busy = false;
                err = "取用户失败：" + GhApi.errText(code, msg);
                host.rebuild();
            }
        });
    }

    private void loadRepos() {
        reposBusy = true;
        GhApi.userRepos(login, "updated", 1, new GhApi.ListCb() {
            public void ok(List<Map<String, Object>> list, boolean fromCache) {
                reposBusy = false;
                repos = list;
                host.rebuild();
            }

            public void fail(int code, String msg) {
                reposBusy = false;
                host.rebuild();
            }
        });
    }

    /** v6.12.5：读关注状态（204 已关注 / 404 未关注） */
    private void loadFollow() {
        followBusy = true;
        GhApi.followOf(login, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                followBusy = false;
                if (r.code == 204) { following = true; followKnown = true; host.rebuild(); }
                else if (r.code == 404) { following = false; followKnown = true; host.rebuild(); }
                else {
                    followKnown = false;      // 未授权/限流：不谎报状态
                    if (r.code != 0) host.toast("读关注状态失败：" + GhApi.errText(r.code, r.msg()));
                }
            }
        });
    }

    /** v6.12.5：切换关注 */
    private void toggleFollow() {
        if (followBusy) { host.toast("上一请求还在跑"); return; }
        if (!followKnown) { loadFollow(); host.toast("先读一下当前关注状态"); return; }
        final boolean want = !following;
        followBusy = true;
        GhApi.follow(login, want, new com.macang.app.core.Http.Cb() {
            public void done(com.macang.app.core.Http.Resp r) {
                followBusy = false;
                if (r.ok()) {
                    following = want;
                    host.toast(want ? "已关注 " + login : "已取消关注 " + login);
                } else {
                    host.toast((want ? "关注失败：" : "取消失败：") + GhApi.errText(r.code, r.msg()));
                }
                host.rebuild();
            }
        });
    }
}
