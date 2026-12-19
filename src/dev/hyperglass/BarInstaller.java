package dev.hyperglass;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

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
        GlassDrawable glass = new GlassDrawable(pill, new Backdrop(backdropView));
        pill.setBackground(glass);
        pill.invalidate();
        Entry entry = new Entry(activity, pill, backdropView, glass, original);
        entry.attach();
        entries.add(entry);
        Log.i(TAG, "installed glass host=" + describe(pill) + " backdrop=" + describe(backdropView)
                + " hostBounds=" + bounds(pill));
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

        Entry(Activity a, View host, View backdrop, GlassDrawable glass, Drawable originalBackground) {
            this.decorRef = new WeakReference<View>(a.getWindow().getDecorView());
            this.host = host;
            this.backdrop = backdrop;
            this.glass = glass;
            this.originalBackground = originalBackground;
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
            try {
                if (host.getBackground() == glass) {
                    host.setBackground(originalBackground);
                    host.invalidate();
                }
            } catch (Throwable ignored) {}
        }
    }

}
