package dev.hyperglass;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class BarInstaller {
    static final String TAG = "HyperGlass";
    private static final BarInstaller INSTANCE = new BarInstaller();
    static BarInstaller get() { return INSTANCE; }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object token = new Object();
    private final List<Entry> entries = new ArrayList<Entry>();
    private WeakReference<Activity> lastActivity = new WeakReference<Activity>(null);
    private int generation;
    private static final long[] RETRY_MS = {0, 120, 320, 700, 1200, 2000, 3000, 4500, 6500};

    private static final String[] ANCHOR_IDS = {
            "bottom_navigator", "bottom_navigation_container", "tab_container_layout",
            "bottomBar", "split_action_bar", "bottom_bar", "bottom_nav"
    };

    private static final Set<String> TAB_LABELS = new HashSet<String>(java.util.Arrays.asList(
            "首页", "朋友", "消息", "我", "我的", "关注", "推荐", "发现", "放映厅",
            "会员购", "动态", "视频", "直播", "社区", "商城", "购物车", "工作台",
            "通讯录", "文档", "邮件", "频道", "理财", "精选", "同城"
    ));

    private static final Set<String> THIRD_PARTY = new HashSet<String>(java.util.Arrays.asList(
            "com.ss.android.ugc.aweme",
            "com.ss.android.yumme.video",
            "com.eg.android.AlipayGphone",
            "tv.danmaku.bili",
            "com.phoenix.read.oversea.gp"
    ));

    private BarInstaller() {}

    void onActivityResumed(Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        if (!allowed(a)) return;
        lastActivity = new WeakReference<Activity>(a);
        final int gen = ++generation;
        main.removeCallbacksAndMessages(token);
        for (final long delay : RETRY_MS) {
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (gen != generation) return;
                    Activity act = lastActivity.get();
                    if (act == null || act.isFinishing() || act.isDestroyed()) return;
                    try { apply(act); }
                    catch (Throwable t) { Log.e(TAG, "install pass failed", t); }
                }
            }, token, delay);
        }
    }

    void onWindowFocus(Activity a) {
        if (a == null || !allowed(a)) return;
        Activity cur = lastActivity.get();
        if (cur != a) return;
        main.postDelayed(new Runnable() {
            @Override public void run() {
                Activity act = lastActivity.get();
                if (act == null || act.isFinishing() || act.isDestroyed()) return;
                try { apply(act); }
                catch (Throwable t) { Log.e(TAG, "focus install pass failed", t); }
            }
        }, token, 180);
    }

    private boolean allowed(Activity a) {
        String pkg = a.getPackageName();
        if (!GlassModule.isTarget(pkg)) return false;
        if ("com.miui.securitycenter".equals(pkg)) {
            String n = a.getClass().getName();
            return n.contains("ApplicationsDetailsActivity") || n.contains("AppManager");
        }
        return true;
    }

    private void apply(Activity activity) {
        View decor = activity.getWindow().getDecorView();
        if (decor == null || decor.getWidth() <= 0 || decor.getHeight() <= 0) return;
        int rw = decor.getWidth();
        int rh = decor.getHeight();
        float density = activity.getResources().getDisplayMetrics().density;
        List<View> pills = findPills(decor, rw, rh, density);
        if (THIRD_PARTY.contains(activity.getPackageName())) {
            for (View v : findThirdPartyPills(decor, rw, rh, density)) {
                if (!pills.contains(v)) pills.add(v);
            }
        }
        if ("com.android.fileexplorer".equals(activity.getPackageName())) {
            View search = findSearchCircle(decor, rw, rh, density);
            if (search != null && !pills.contains(search)) pills.add(search);
        }
        removeStale(decor, activity);
        // If an inner pill is now known, drop any outer container we may have dressed earlier.
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            for (View p : pills) {
                if (p != e.host && isDescendantOf(p, e.host)) {
                    entries.remove(i);
                    e.dispose();
                    break;
                }
            }
        }
        clampEntries(activity);
        for (View pill : pills) {
            try {
                Entry existing = findEntry(pill);
                if (existing != null) {
                    existing.ensure();
                    continue;
                }
                boolean wrapsExisting = false;
                for (Entry e : entries) {
                    if (e.host != pill && isDescendantOf(e.host, pill)) { wrapsExisting = true; break; }
                }
                if (wrapsExisting) continue;
                View backdropView = findBackdrop(pill, decor, rw, rh);
                if (backdropView == null) {
                    Log.w(TAG, "no backdrop for " + describe(pill));
                    continue;
                }
                install(activity, pill, backdropView);
            } catch (Throwable t) {
                Log.e(TAG, "could not install on " + describe(pill), t);
            }
        }
    }

    private void clampEntries(Activity activity) {
        while (entries.size() > 24) {
            Entry e = entries.remove(0);
            e.dispose();
        }
    }

    private void removeStale(View decor, Activity activity) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (!e.host.isAttachedToWindow() || e.decorRef.get() != decor || e.host.getWindowToken() == null) {
                entries.remove(i);
                e.dispose();
            }
        }
    }

    private Entry findEntry(View host) {
        for (Entry e : entries) {
            if (e.host == host) return e;
        }
        return null;
    }

    private void install(Activity activity, View pill, View backdropView) {
        Drawable original = pill.getBackground();
        Boolean darkOverride = THIRD_PARTY.contains(activity.getPackageName()) ? detectBarDark(pill) : null;
        GlassDrawable glass = new GlassDrawable(pill, new Backdrop(backdropView), darkOverride);
        pill.setBackground(glass);
        pill.invalidate();
        Entry entry = new Entry(activity, pill, backdropView, glass, original);
        entry.attach();
        entries.add(entry);
        if ("tv.danmaku.bili".equals(activity.getPackageName())) entry.setupBilibili(activity);
        if (THIRD_PARTY.contains(activity.getPackageName())) entry.setupCompact(activity);
        Log.i(TAG, "installed glass host=" + describe(pill) + " backdrop=" + describe(backdropView)
                + " hostBounds=" + bounds(pill));
    }

    private static Boolean detectBarDark(View bar) {
        try {
            Drawable bg = bar.getBackground();
            int bgColor = 0;
            boolean hasBgColor = false;
            if (bg instanceof ColorDrawable) {
                bgColor = ((ColorDrawable) bg).getColor();
                hasBgColor = Color.alpha(bgColor) > 16;
            } else if (bg instanceof GradientDrawable) {
                ColorStateList csl = ((GradientDrawable) bg).getColor();
                if (csl != null) {
                    bgColor = csl.getDefaultColor();
                    hasBgColor = Color.alpha(bgColor) > 16;
                }
            }
            if (hasBgColor) {
                return luminance(bgColor) < 0.5f;
            }
        } catch (Throwable ignored) {}
        try {
            List<TextView> labels = new ArrayList<TextView>();
            collectTabLabels(bar, labels, 0);
            int light = 0, dark = 0;
            for (TextView tv : labels) {
                if (tv.getVisibility() != View.VISIBLE || tv.getText() == null || tv.getText().length() == 0) continue;
                float lum = luminance(tv.getCurrentTextColor());
                if (lum > 0.58f) light++;
                else if (lum < 0.45f) dark++;
            }
            if (light + dark > 0) return light > dark;
        } catch (Throwable ignored) {}
        return null;
    }

    private static float luminance(int color) {
        float r = Color.red(color) / 255f;
        float g = Color.green(color) / 255f;
        float b = Color.blue(color) / 255f;
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    private static void collectTabLabels(View v, List<TextView> out, int depth) {
        if (v.getVisibility() != View.VISIBLE || depth > 5 || out.size() >= 16) return;
        if (v instanceof TextView) {
            out.add((TextView) v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTabLabels(g.getChildAt(i), out, depth + 1);
        }
    }

    private static List<View> findThirdPartyPills(View decor, int rw, int rh, float density) {
        List<View> rows = new ArrayList<View>();
        collectTabRows(decor, rows, rw, rh, density);
        Set<View> unique = new HashSet<View>();
        List<View> list = new ArrayList<View>();
        for (View v : rows) if (unique.add(v)) list.add(v);
        // prefer the innermost matching row, then climb to a backgrounded bar container
        Collections.sort(list, new Comparator<View>() {
            @Override public int compare(View a, View b) {
                long aa = (long) a.getWidth() * a.getHeight();
                long bb = (long) b.getWidth() * b.getHeight();
                return aa < bb ? -1 : (aa > bb ? 1 : 0);
            }
        });
        List<View> bars = new ArrayList<View>();
        for (View row : list) {
            boolean contained = false;
            for (View r : bars) if (isDescendantOf(row, r)) { contained = true; break; }
            if (contained) continue;
            View bar = climbBarContainer(row, rw, rh, density);
            if (bar == null) continue;
            String bid = idName(bar).toLowerCase();
            if (bid.contains("logo") || bid.contains("splash")) continue;
            bars.add(bar);
        }
        return bars;
    }

    private static void collectTabRows(View v, List<View> out, int rw, int rh, float density) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            if (isTabRow(g, rw, rh, density)) out.add(g);
            for (int i = 0; i < g.getChildCount(); i++) collectTabRows(g.getChildAt(i), out, rw, rh, density);
        }
    }

    private static boolean isTabRow(ViewGroup g, int rw, int rh, float density) {
        int w = g.getWidth(), h = g.getHeight();
        if (w < rw * 0.55f || h < 34f * density || h > 120f * density) return false;
        int[] loc = new int[2];
        g.getLocationOnScreen(loc);
        int bottom = loc[1] + h;
        if (bottom < rh - 30f * density || loc[1] < rh * 0.70f) return false;
        List<View> children = new ArrayList<View>();
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() == View.VISIBLE && c.getWidth() > 0 && c.getHeight() > 0) children.add(c);
        }
        if (children.size() < 2 || children.size() > 7) return false;
        int minW = Integer.MAX_VALUE, maxW = 0, both = 0, labels = 0;
        for (View c : children) {
            if (c.getWidth() < w * 0.08f || c.getHeight() < h * 0.35f) return false;
            minW = Math.min(minW, c.getWidth());
            maxW = Math.max(maxW, c.getWidth());
            if (hasTabImage(c, 0) && hasTabText(c, 0)) both++;
            if (hasKnownTabLabel(c, 0)) labels++;
        }
        if (maxW <= 0 || (maxW - minW) > maxW * 0.35f) return false;
        int threshold = Math.max(2, (int) Math.ceil(children.size() * 0.6f));
        // Navigation tabs either carry icon + label, or are text-only with known tab names
        // (Douyin/Hongguo style). The latter keeps ad/logo/dialog button rows out.
        return both >= threshold || labels >= threshold;
    }

    private static boolean hasKnownTabLabel(View v, int depth) {
        if (depth > 5) return false;
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && TAB_LABELS.contains(t.toString().trim())) return true;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasKnownTabLabel(g.getChildAt(i), depth + 1)) return true;
        }
        return false;
    }

    private static boolean hasTabImage(View v, int depth) {
        if (depth > 5) return false;
        if (v instanceof android.widget.ImageView) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasTabImage(g.getChildAt(i), depth + 1)) return true;
        }
        return false;
    }

    private static boolean hasTabText(View v, int depth) {
        if (depth > 5) return false;
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            return t != null && t.length() > 0;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (hasTabText(g.getChildAt(i), depth + 1)) return true;
        }
        return false;
    }

    private static View climbBarContainer(View row, int rw, int rh, float density) {
        View best = row;
        View cur = row;
        for (int i = 0; i < 3; i++) {
            ViewParent p = cur.getParent();
            if (!(p instanceof ViewGroup)) break;
            ViewGroup pg = (ViewGroup) p;
            int w = pg.getWidth(), h = pg.getHeight();
            if (w < rw * 0.55f || h < 34f * density || h > 120f * density) break;
            int[] loc = new int[2];
            pg.getLocationOnScreen(loc);
            int bottom = loc[1] + h;
            if (bottom < rh - 30f * density || loc[1] < rh * 0.70f) break;
            if (pg.getBackground() != null || isKnownBarClass(pg)) best = pg;
            cur = pg;
        }
        return best;
    }

    private static View findDescendantByContentDescription(View v, String needle, int depth) {
        if (depth > 5 || v.getVisibility() != View.VISIBLE) return null;
        CharSequence d = v.getContentDescription();
        if (d != null && d.toString().contains(needle) && v.isClickable()) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findDescendantByContentDescription(g.getChildAt(i), needle, depth + 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static View findBottomNavigationAncestor(View v, int depth) {
        if (depth > 4) return null;
        ViewParent p = v.getParent();
        if (!(p instanceof ViewGroup)) return null;
        ViewGroup pg = (ViewGroup) p;
        String id = idName(pg);
        String cls = pg.getClass().getSimpleName();
        if (id.contains("bottom_navigation") || cls.contains("TabHost")) return pg;
        return findBottomNavigationAncestor(pg, depth + 1);
    }

    static String describe(View v) {
        if (v == null) return "null";
        return v.getClass().getName() + "#" + idName(v);
    }

    private static String idName(View v) {
        int id = v.getId();
        if (id == View.NO_ID) return "no-id";
        try {
            return v.getResources().getResourceEntryName(id);
        } catch (Throwable t) {
            return "0x" + Integer.toHexString(id);
        }
    }

    private static String bounds(View v) {
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return loc[0] + "," + loc[1] + " " + v.getWidth() + "x" + v.getHeight();
    }

    private static boolean isKnownBarClass(View v) {
        Class<?> c = v.getClass();
        while (c != null) {
            String n = c.getName();
            if ("miuix.bottomnavigation.BottomNavigator".equals(n)) return true;
            if (n.endsWith("CalendarBottomNavigator")) return true;
            if (n.endsWith("BottomTabLayoutMiux4")) return true;
            c = c.getSuperclass();
        }
        return false;
    }

    private static boolean hasAnchorId(View v) {
        int id = v.getId();
        if (id == View.NO_ID) return false;
        try {
            String n = v.getResources().getResourceEntryName(id);
            for (String a : ANCHOR_IDS) {
                if (a.equals(n)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void collectAnchors(View v, List<View> out) {
        if (v == null || v.getVisibility() != View.VISIBLE) return;
        boolean anchor = hasAnchorId(v) || isKnownBarClass(v);
        if (anchor) {
            out.add(v);
            // do not descend into a known anchor: one bar per anchor is enough,
            // but still allow nested known anchors to be found by the generic pass.
        }
        if (v instanceof ViewGroup && !anchor) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collectAnchors(g.getChildAt(i), out);
            }
        }
    }

    private static void collectByIdName(View v, String name, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        int id = v.getId();
        if (id != View.NO_ID) {
            try {
                if (name.equals(v.getResources().getResourceEntryName(id))) {
                    out.add(v);
                }
            } catch (Throwable ignored) {}
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collectByIdName(g.getChildAt(i), name, out);
            }
        }
    }

    private static View findPillForAnchor(View anchor, int rw, int rh, float density) {
        List<View> icons = new ArrayList<View>();
        collectByIdName(anchor, "navigation_icon", icons);
        if (icons.size() < 2) {
            // fallback: clickable image buttons or buttons inside the anchor
            collectClickableImages(anchor, icons);
        }
        if (icons.size() < 2) {
            icons.clear();
            collectButtons(anchor, icons);
        }
        if (icons.size() < 2) {
            icons.clear();
            collectActionMenuItemViews(anchor, icons);
        }
        if (icons.size() < 2) return null;
        View lca = commonAncestor(icons, anchor);
        if (lca == null) return null;
        return climbToPill(lca, anchor, rw, rh, density, 2);
    }

    private static void collectClickableImages(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectClickableImages(g.getChildAt(i), out);
            return;
        }
        if (v instanceof android.widget.ImageView && v.isClickable()) {
            out.add(v);
        }
    }

    private static void collectActionMenuItemViews(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v.getClass().getName().contains("ActionMenuItemView")) {
            if (v.isClickable()) out.add(v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectActionMenuItemViews(g.getChildAt(i), out);
        }
    }

    private static void collectButtons(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof android.widget.Button) {
            out.add(v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectButtons(g.getChildAt(i), out);
        }
    }

    private static View commonAncestor(List<View> items, View bound) {
        View cur = items.get(0);
        while (cur != null) {
            boolean all = true;
            for (View item : items) {
                if (!isDescendantOf(item, cur)) { all = false; break; }
            }
            if (all) return cur;
            if (cur == bound) break;
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return null;
    }

    private static boolean isDescendantOf(View v, View ancestor) {
        if (v == ancestor) return true;
        ViewParent p = v.getParent();
        while (p != null) {
            if (p == ancestor) return true;
            p = p.getParent();
        }
        return false;
    }

    private static View climbToPill(View start, View bound, int rw, int rh, float density, int minItems) {
        View cur = start;
        View fallback = null;
        while (cur != null) {
            if (cur instanceof ViewGroup && isPillGeometry(cur, rw, rh, density)) {
                if (fallback == null) fallback = cur;
                Drawable bg = cur.getBackground();
                if (bg != null || isKnownBarClass(cur)) return cur;
            }
            if (cur == bound) break;
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return fallback;
    }

    private static boolean isPillGeometry(View v, int rw, int rh, float density) {
        int w = v.getWidth();
        int h = v.getHeight();
        if (w <= 0 || h <= 0) return false;
        int minH = Math.round(34f * density);
        int maxH = Math.round(120f * density);
        if (h < minH || h > maxH) return false;
        if (w < rw * 0.42f || w > rw + 2) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        int bottom = loc[1] + h;
        return bottom >= rh * 0.80f && loc[1] >= rh * 0.55f;
    }

    private static List<View> findPills(View decor, int rw, int rh, float density) {
        List<View> raw = new ArrayList<View>();
        List<View> anchors = new ArrayList<View>();
        collectAnchors(decor, anchors);
        Set<View> seenAnchors = new HashSet<View>();
        for (View anchor : anchors) {
            if (!seenAnchors.add(anchor)) continue;
            try {
                if (!isAnchorVisibleNearBottom(anchor, rh)) {
                    // still try because some anchors are full-height containers
                }
                View pill = findPillForAnchor(anchor, rw, rh, density);
                if (pill != null) raw.add(pill);
            } catch (Throwable t) {
                Log.w(TAG, "anchor scan failed: " + describe(anchor), t);
            }
        }
        // generic pass: group navigation icons near the bottom, derive the capsule for each group
        try {
            List<View> icons = new ArrayList<View>();
            collectByIdName(decor, "navigation_icon", icons);
            List<List<View>> clusters = new ArrayList<List<View>>();
            int threshold = Math.round(80f * density);
            for (View icon : icons) {
                int[] loc = new int[2];
                icon.getLocationOnScreen(loc);
                if (loc[1] < rh * 0.74f) continue;
                List<View> target = null;
                for (List<View> c : clusters) {
                    int[] cl = new int[2];
                    c.get(0).getLocationOnScreen(cl);
                    if (Math.abs(cl[1] - loc[1]) <= threshold) { target = c; break; }
                }
                if (target == null) {
                    target = new ArrayList<View>();
                    clusters.add(target);
                }
                target.add(icon);
            }
            for (List<View> c : clusters) {
                if (c.size() < 2) continue;
                View lca = commonAncestor(c, decor);
                if (lca == null) continue;
                View pill = climbToPill(lca, decor, rw, rh, density, 2);
                if (pill != null) raw.add(pill);
            }
        } catch (Throwable t) {
            Log.w(TAG, "icon scan failed", t);
        }
        // dedupe and prefer innermost containers
        Set<View> unique = new HashSet<View>();
        List<View> list = new ArrayList<View>();
        for (View v : raw) if (unique.add(v)) list.add(v);
        Collections.sort(list, new Comparator<View>() {
            @Override public int compare(View a, View b) {
                long aa = (long) a.getWidth() * a.getHeight();
                long bb = (long) b.getWidth() * b.getHeight();
                return aa < bb ? -1 : (aa > bb ? 1 : 0);
            }
        });
        List<View> result = new ArrayList<View>();
        for (View v : list) {
            boolean containsOther = false;
            for (View r : result) {
                if (isDescendantOf(r, v)) { containsOther = true; break; }
            }
            if (containsOther) continue;
            result.add(v);
        }
        return result;
    }

    private static boolean isAnchorVisibleNearBottom(View anchor, int rh) {
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int bottom = loc[1] + anchor.getHeight();
        return bottom >= rh * 0.70f;
    }

    private static View findSearchCircle(View decor, int rw, int rh, float density) {
        List<View> found = new ArrayList<View>();
        collectSearchCandidates(decor, found, rh, density);
        return found.isEmpty() ? null : found.get(0);
    }

    private static void collectSearchCandidates(View v, List<View> out, int rh, float density) {
        if (v.getVisibility() != View.VISIBLE) return;
        try {
            CharSequence cd = v.getContentDescription();
            if (cd != null && "搜索".equals(cd.toString()) && v.isClickable() && v.getBackground() != null) {
                int w = v.getWidth(), h = v.getHeight();
                if (w > 0 && h > 0
                        && w >= 40f * density && w <= 90f * density
                        && h >= 40f * density && h <= 90f * density
                        && Math.abs(w - h) <= Math.round(10f * density)) {
                    int[] loc = new int[2];
                    v.getLocationOnScreen(loc);
                    if (loc[1] > rh * 0.78f) out.add(v);
                }
            }
        } catch (Throwable ignored) {}
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectSearchCandidates(g.getChildAt(i), out, rh, density);
        }
    }

    private static View findBackdrop(View pill, View decor, int rw, int rh) {
        int[] pillLoc = new int[2];
        pill.getLocationOnScreen(pillLoc);
        long rootArea = (long) rw * rh;
        View child = pill;
        ViewParent parent = pill.getParent();
        while (parent instanceof ViewGroup) {
            ViewGroup pg = (ViewGroup) parent;
            if (pg == decor) break;
            View best = null;
            long bestScore = 0;
            for (int i = 0; i < pg.getChildCount(); i++) {
                View s = pg.getChildAt(i);
                if (s == child) continue;
                if (s.getVisibility() != View.VISIBLE || s.getAlpha() < 0.05f) continue;
                int w = s.getWidth(), h = s.getHeight();
                if (w <= 0 || h <= 0) continue;
                if (w < rw * 0.55f) continue;
                long area = (long) w * h;
                if (area < rootArea * 0.18) continue;
                int[] loc = new int[2];
                s.getLocationOnScreen(loc);
                int sBottom = loc[1] + h;
                int sTop = loc[1];
                // must be behind (or at least reach) the pill's vertical band
                if (sBottom < pillLoc[1] + pill.getHeight() * 0.55f) continue;
                if (sTop > pillLoc[1] + pill.getHeight()) continue;
                String cn = s.getClass().getName();
                String sid = idName(s);
                if (cn.contains("StatusBar") || cn.contains("NavigationBar") || cn.contains("Toast")
                        || cn.contains("PopupWindow") || cn.contains("Scrim") || cn.contains("DimView")
                        || sid.contains("navigation") || sid.contains("status_bar") || sid.contains("ghost")
                        || sid.contains("mask")) continue;
                long score = area;
                if (s instanceof ViewGroup && ((ViewGroup) s).getChildCount() > 0) score += area / 8;
                if (score > bestScore) { bestScore = score; best = s; }
            }
            if (best != null) return best;
            child = pg;
            parent = pg.getParent();
        }
        return null;
    }

    static final class Entry {
        final WeakReference<View> decorRef;
        final View host;
        final View backdrop;
        GlassDrawable glass;
        final Drawable originalBackground;
        private ViewTreeObserver vto;
        private boolean listening;
        private boolean staleLatch;
        private View hiddenView;
        private int hiddenOriginalVisibility;
        private View liftedView;
        private float liftBaseY;
        private float liftOffset;
        private float liftBaseScaleX = 1f;
        private float liftBaseScaleY = 1f;
        private View compactView;
        private float compactBaseScaleX = 1f;
        private float compactBaseScaleY = 1f;
        private float compactBaseTranslationY;

        Entry(Activity a, View host, View backdrop, GlassDrawable glass, Drawable originalBackground) {
            this.decorRef = new WeakReference<View>(a.getWindow().getDecorView());
            this.host = host;
            this.backdrop = backdrop;
            this.glass = glass;
            this.originalBackground = originalBackground;
        }

        void setupBilibili(Activity a) {
            try {
                View publish = findDescendantByContentDescription(host, "发布", 0);
                if (publish != null && publish != host) {
                    hiddenView = publish;
                    hiddenOriginalVisibility = publish.getVisibility();
                    publish.setVisibility(View.GONE);
                }
                View bar = findBottomNavigationAncestor(host, 0);
                if (bar != null) {
                    liftedView = bar;
                    liftBaseY = bar.getTranslationY();
                    liftOffset = a.getResources().getDisplayMetrics().density * 16f;
                    liftBaseScaleX = bar.getScaleX();
                    liftBaseScaleY = bar.getScaleY();
                    bar.setTranslationY(liftBaseY - liftOffset);
                    bar.setScaleX(liftBaseScaleX * 0.92f);
                    bar.setScaleY(liftBaseScaleY * 0.92f);
                }
            } catch (Throwable t) {
                Log.w(TAG, "bilibili extras failed", t);
            }
        }

        void setupCompact(Activity a) {
            if ("tv.danmaku.bili".equals(a.getPackageName())) return;
            try {
                compactView = host;
                compactBaseScaleX = host.getScaleX();
                compactBaseScaleY = host.getScaleY();
                compactBaseTranslationY = host.getTranslationY();
                host.setScaleX(compactBaseScaleX * 0.92f);
                host.setScaleY(compactBaseScaleY * 0.92f);
                host.setTranslationY(compactBaseTranslationY - a.getResources().getDisplayMetrics().density * 12f);
            } catch (Throwable t) {
                Log.w(TAG, "compact extras failed", t);
            }
        }

        private void keepExtras() {
            try {
                if (hiddenView != null && hiddenView.getVisibility() != View.GONE) hiddenView.setVisibility(View.GONE);
                if (liftedView != null) {
                    liftedView.setTranslationY(liftBaseY - liftOffset);
                    liftedView.setScaleX(liftBaseScaleX * 0.92f);
                    liftedView.setScaleY(liftBaseScaleY * 0.92f);
                }
                if (compactView != null) {
                    compactView.setScaleX(compactBaseScaleX * 0.92f);
                    compactView.setScaleY(compactBaseScaleY * 0.92f);
                    compactView.setTranslationY(compactBaseTranslationY - host.getResources().getDisplayMetrics().density * 12f);
                }
            } catch (Throwable ignored) {}
        }

        private void restoreExtras() {
            try {
                if (hiddenView != null) hiddenView.setVisibility(hiddenOriginalVisibility);
                if (liftedView != null) {
                    liftedView.setTranslationY(liftBaseY);
                    liftedView.setScaleX(liftBaseScaleX);
                    liftedView.setScaleY(liftBaseScaleY);
                }
                if (compactView != null) {
                    compactView.setScaleX(compactBaseScaleX);
                    compactView.setScaleY(compactBaseScaleY);
                    compactView.setTranslationY(compactBaseTranslationY);
                }
            } catch (Throwable ignored) {}
        }

        void attach() {
            host.setBackground(glass);
            ensure();
            host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { ensure(); }
                @Override public void onViewDetachedFromWindow(View v) { stopListening(); }
            });
        }

        void ensure() {
            if (host.getBackground() != glass) {
                host.setBackground(glass);
                host.invalidate();
            }
            keepExtras();
            if (listening) return;
            try {
                vto = backdrop.getViewTreeObserver();
                vto.addOnDrawListener(drawListener);
                listening = true;
            } catch (Throwable t) {
                Log.w(TAG, "could not listen to backdrop", t);
            }
        }

        private final ViewTreeObserver.OnDrawListener drawListener = new ViewTreeObserver.OnDrawListener() {
            @Override public void onDraw() {
                if (!host.isAttachedToWindow()) return;
                if (host.getBackground() != glass) host.setBackground(glass);
                boolean stale;
                if (staleLatch && !backdrop.isDirty()) stale = false;
                else stale = true;
                staleLatch = stale;
                if (stale) host.invalidate();
            }
        };

        void stopListening() {
            if (listening) {
                try { if (vto != null && vto.isAlive()) vto.removeOnDrawListener(drawListener); } catch (Throwable ignored) {}
                listening = false;
            }
        }

        void dispose() {
            stopListening();
            restoreExtras();
            try {
                if (host.getBackground() == glass) {
                    host.setBackground(originalBackground);
                    host.invalidate();
                }
            } catch (Throwable ignored) {}
        }
    }

}
