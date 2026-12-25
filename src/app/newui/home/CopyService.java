// SPDX-License-Identifier: GPL-3.0-or-later

package app.newui.home;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Reads another launcher's home screen, once, when the user asked for it in ImportActivity and
 * switched this on: it opens that home screen, turns its pages, opens its folders, notes the apps
 * and widgets with their places, and switches itself off. It looks into no other app.
 */
public final class CopyService extends AccessibilityService {
    static ComponentName wanted;
    static CopyService on;
    static Store result;
    static boolean failed;

    private static final int PAGES = 20;
    private boolean busy;
    private String launcher;
    private int wide, high;
    private List<App> apps;

    /** One thing on a page. */
    private static final class Thing {
        final Rect at = new Rect();
        App app;
        String folder;  // its name
        final List<App> in = new ArrayList<>();
        String widget, label;  // whose, and what it is called
        boolean large;
        AccessibilityNodeInfo node;
    }

    @Override
    protected void onServiceConnected() {
        on = this;
        if (wanted != null) begin();
        else disableSelf();  // nobody asked: it is of no use
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override
    public boolean onUnbind(Intent i) {
        on = null;
        return super.onUnbind(i);
    }

    void begin() {
        if (busy || wanted == null) return;
        busy = true;
        launcher = wanted.getPackageName();
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.packageNames = new String[] {launcher};
            setServiceInfo(info);
        }
        ComponentName home = wanted;
        wanted = null;
        Toast.makeText(this, R.string.copy_reading, Toast.LENGTH_LONG).show();
        new Thread(() -> {
            Store s = null;
            try {
                s = read(home);
            } catch (InterruptedException | RuntimeException e) {
                Log.w("NewUI", "the home screen was not read", e);
            }
            result = s;
            failed = s == null;
            busy = false;
            startActivity(new Intent(this, ImportActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            on = null;
            disableSelf();
        }, "copy").start();
    }

    private void open(ComponentName home) throws InterruptedException {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(home).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Thread.sleep(1800);
    }

    /** The launcher's window; null where another app has come before it. */
    private AccessibilityNodeInfo root() throws InterruptedException {
        for (int i = 0; i < 12; i++) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null && launcher.contentEquals(String.valueOf(r.getPackageName()))) return r;
            Thread.sleep(300);
        }
        return null;
    }

    private Store read(ComponentName home) throws InterruptedException {
        apps = Apps.read(this, 48, Prefs.ORIGINAL, 0);
        DisplayMetrics m = new DisplayMetrics();
        getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(m);
        wide = m.widthPixels;
        high = m.heightPixels;
        open(home);
        if (root() == null) return null;
        open(home);  // a second time brings the first page, or closes what was open
        for (int i = 0; i < PAGES && turn(false); i++) Thread.sleep(700);

        List<List<Thing>> pages = new ArrayList<>();
        List<Thing> dock = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < PAGES; i++) {
            AccessibilityNodeInfo r = root();
            if (r == null) return pages.isEmpty() ? null : store(pages, dock);
            List<Thing> all = new ArrayList<>(), page = new ArrayList<>(), foot = new ArrayList<>();
            gather(r, all, false);
            for (Thing t : all) (foot(t, all) ? foot : page).add(t);
            // The dock is one line: a search bar under it has things to touch too.
            int most = 0, line = 0;
            for (Thing t : foot) {
                int n = 0;
                for (Thing o : foot) if (Math.abs(o.at.centerY() - t.at.centerY()) < t.at.height() / 3) n++;
                if (n > most) {
                    most = n;
                    line = t.at.centerY();
                }
            }
            int dockLine = line;
            foot.removeIf(t -> Math.abs(t.at.centerY() - dockLine) > t.at.height() / 3);
            StringBuilder key = new StringBuilder();
            for (Thing t : page) key.append(t.label).append(t.at.toShortString());
            if (!page.isEmpty() && !seen.add(key.toString())) break;  // the last page did not turn, or they go round
            for (Thing t : page) look(t, home);
            if (dock.isEmpty()) {
                for (Thing t : foot) look(t, home);
                dock.addAll(foot);
            }
            pages.add(page);
            if (!turn(true)) break;
            Thread.sleep(1000);
        }
        for (int i = pages.size() - 1; i > 0 && pages.get(i).isEmpty(); i--) pages.remove(i);
        boolean any = !dock.isEmpty();
        for (List<Thing> p : pages) any |= !p.isEmpty();
        return any ? store(pages, dock) : null;
    }

    /** The next page, or the one before; false where there is none. */
    private boolean turn(boolean on) throws InterruptedException {
        AccessibilityNodeInfo r = root(), best = null;
        if (r == null) return false;
        int most = 0;
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        flat(r, all, 0);
        AccessibilityNodeInfo.AccessibilityAction way = on ? AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD;
        for (AccessibilityNodeInfo n : all) {
            Rect at = new Rect();
            n.getBoundsInScreen(at);
            // The pages fill the screen; a list in a widget is smaller, and is not asked.
            if (!n.getActionList().contains(way) || at.width() < wide * 0.8f || at.height() < high * 0.5f || widget(n)) continue;
            if (at.width() * at.height() > most) {
                most = at.width() * at.height();
                best = n;
            }
        }
        return best != null && best.performAction(way.getId());
    }

    private static void flat(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int deep) {
        if (n == null || deep > 30 || out.size() > 3000) return;
        out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) flat(n.getChild(i), out, deep + 1);
    }

    private static boolean widget(AccessibilityNodeInfo n) {
        return String.valueOf(n.getClassName()).contains("WidgetHostView");
    }

    private static String said(CharSequence s) {
        return s == null ? "" : s.toString().trim();
    }

    /** The app a name on the home screen is for; a number of new messages may stand behind it. */
    private App app(AccessibilityNodeInfo n) {
        String text = said(n.getText()), told = said(n.getContentDescription());
        for (App a : apps) if (a.name.equalsIgnoreCase(text) || a.name.equalsIgnoreCase(told)) return a;
        App best = null;
        String low = told.toLowerCase(Locale.getDefault());
        for (App a : apps) if (low.startsWith(a.key + ",") || low.startsWith(a.key + " ,") || low.startsWith(a.key + "\n")) if (best == null || a.name.length() > best.name.length()) best = a;
        return best;
    }

    /** Apps, folders and widgets that can be seen under a node. */
    private void gather(AccessibilityNodeInfo n, List<Thing> out, boolean inFolder) {
        if (n == null || out.size() > 200) return;
        Rect at = new Rect();
        n.getBoundsInScreen(at);
        boolean here = n.isVisibleToUser() && at.centerX() > 0 && at.centerX() < wide && at.width() > 8 && at.height() > 8;
        if (widget(n)) {
            if (!here) return;
            Thing t = new Thing();
            t.at.set(at);
            t.large = true;
            t.label = said(n.getContentDescription());
            List<AccessibilityNodeInfo> all = new ArrayList<>();
            flat(n, all, 0);
            for (AccessibilityNodeInfo c : all) {
                String id = c.getViewIdResourceName();
                int colon = id == null ? -1 : id.indexOf(":id/");
                if (colon <= 0) continue;
                String whose = id.substring(0, colon);
                if (whose.equals("android") || whose.equals(launcher)) continue;
                t.widget = whose;
                break;
            }
            Log.i("NewUI", "read widget \"" + t.label + "\" of " + t.widget + " " + at.toShortString());
            out.add(t);
            return;
        }
        boolean called = said(n.getContentDescription()).toLowerCase(Locale.getDefault()).contains("folder");
        if (here && !n.isEditable() && !String.valueOf(n.getClassName()).contains("EditText") && (n.isClickable() || n.isLongClickable() || called) && at.width() < wide * 0.45f && at.height() < high * 0.25f) {
            App a = app(n);
            String name = said(n.getText()).isEmpty() ? said(n.getContentDescription()) : said(n.getText());
            boolean text = String.valueOf(n.getClassName()).endsWith("TextView");
            boolean folder = a == null && !inFolder && !name.isEmpty() && (!text || called) && at.width() > wide / 12 && (n.isLongClickable() || called);
            if (a == null && !folder && !name.isEmpty()) Log.i("NewUI", "passed over " + n.getClassName() + " \"" + name + "\" " + n.isLongClickable() + " " + at.toShortString());
            if (a != null || folder) {
                Thing t = new Thing();
                t.at.set(at);
                t.app = a;
                t.label = name;
                t.node = n;
                if (folder) t.folder = title(n, name);
                Log.i("NewUI", "read " + (a != null ? "app " : "folder ") + name.replace('\n', ' ') + " " + n.getClassName() + " " + at.toShortString());
                out.add(t);
                return;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) gather(n.getChild(i), out, inFolder);
    }

    /** A folder's own name: what is written under it, else what is said of it without the rest. */
    private String title(AccessibilityNodeInfo n, String told) {
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c != null && !said(c.getText()).isEmpty() && app(c) == null) return said(c.getText());
        }
        String s = told.replaceFirst("(?i)^folder\\s*[:,]?\\s*", "").replaceFirst("(?i)[,.]?\\s*\\d+\\s+(items?|apps?).*$", "").replaceFirst("(?i),\\s*folder.*$", "").trim();
        return s.isEmpty() || s.toLowerCase(Locale.ROOT).startsWith("unnamed") ? getString(R.string.apps) : s;
    }

    /** Whether a thing lies in the dock: in the part of the launcher that is named so, else in the lowest line. */
    private boolean foot(Thing t, List<Thing> all) {
        if (t.large) return false;
        AccessibilityNodeInfo n = t.node;
        for (int i = 0; n != null && i < 12; i++, n = n.getParent()) {
            String id = String.valueOf(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
            if (id.contains("hotseat") || id.endsWith("/dock")) return true;
            if (id.contains("workspace")) return false;
        }
        int low = 0;
        for (Thing o : all) if (!o.large) low = Math.max(low, o.at.centerY());
        return low > high * 0.79f && Math.abs(low - t.at.centerY()) < t.at.height() / 2;
    }

    /** Opens a folder, notes what is in it and closes it. */
    private void look(Thing t, ComponentName home) throws InterruptedException {
        if (t.folder == null || t.node == null) return;
        t.node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        Thread.sleep(1100);
        AccessibilityNodeInfo r = getRootInActiveWindow();
        if (r == null || !launcher.contentEquals(String.valueOf(r.getPackageName()))) {  // it was no folder but something that opens
            open(home);
            t.folder = null;
            return;
        }
        for (int page = 0; page < 5; page++) {
            List<Thing> in = new ArrayList<>();
            gather(r, in, true);
            int before = t.in.size();
            for (Thing i : in) if (i.app != null && !t.in.contains(i.app) && !low(i)) t.in.add(i.app);
            if (t.in.size() == before && page > 0) break;
            AccessibilityNodeInfo more = null;
            List<AccessibilityNodeInfo> all = new ArrayList<>();
            flat(r, all, 0);
            for (AccessibilityNodeInfo n : all) {
                Rect at = new Rect();
                n.getBoundsInScreen(at);
                if (n.isVisibleToUser() && n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD) && at.width() < wide * 0.98f && !widget(n)) more = n;
            }
            if (more == null || !more.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break;
            Thread.sleep(800);
            r = root();
            if (r == null) break;
        }
        Log.i("NewUI", "in the folder " + t.folder + ": " + t.in.size());
        performGlobalAction(GLOBAL_ACTION_BACK);
        Thread.sleep(900);
    }

    /** Still in the dock under an open folder. */
    private boolean low(Thing t) {
        AccessibilityNodeInfo n = t.node;
        for (int i = 0; n != null && i < 12; i++, n = n.getParent()) if (String.valueOf(n.getViewIdResourceName()).toLowerCase(Locale.ROOT).contains("hotseat")) return true;
        return false;
    }

    // ---- into places ----

    private Store store(List<List<Thing>> pages, List<Thing> dock) {
        List<Thing> small = new ArrayList<>(), all = new ArrayList<>();
        for (List<Thing> p : pages) for (Thing t : p) {
            all.add(t);
            if (!t.large) small.add(t);
        }
        // An app's view is as wide as its place on most home screens; where it is not, the middles tell.
        int columns = 4;
        double least = 1e9;
        float left = 0, step = wide / 4f;
        for (int n = 3; n <= 7; n++) for (float part = 0.80f; part <= 1.001f; part += 0.01f) {
            float w = wide * part / n, x0 = (wide - wide * part) / 2;
            double sum = 0;
            for (Thing t : all) {
                double at = t.large ? (t.at.left - x0) / w : (t.at.centerX() - x0) / w - 0.5, off = (at - Math.round(at)) * w / wide;
                if (Math.round(at) < 0 || Math.round(at) >= n) off = 0.2;
                sum += off * off * (t.large ? 0.3 : 1);
                if (!t.large && t.at.width() > w * 1.12f) sum += 0.01;
            }
            double mean = Math.sqrt(sum / Math.max(1, all.size())) + 0.003 * n;
            for (Thing t : small) if (Math.abs(t.at.width() - w) < w * 0.05f) { mean -= 0.006; break; }
            if (mean < least) {
                least = mean;
                columns = n;
                left = x0;
                step = w;
            }
        }
        // The rows: the least way from one line of apps to the next, else an app's height.
        float line = 0;
        List<Integer> ys = new ArrayList<>();
        for (List<Thing> p : pages) for (Thing a : p) for (Thing b : p) if (!a.large && !b.large) {
            int d = Math.abs(a.at.centerY() - b.at.centerY());
            if (d > high * 0.06f) ys.add(d);
        }
        ys.sort(null);
        if (!ys.isEmpty()) line = ys.get(0);
        else for (Thing t : small) line = Math.max(line, t.at.height());
        if (line < high * 0.07f || line > high * 0.2f) line = high * 0.13f;
        int foot = Math.round(high * 0.84f), top = high;
        for (Thing t : dock) foot = Math.min(foot, t.at.top);
        // Where the first row begins: the lines of the apps carried up as far as the screen goes.
        float mid = -1;
        for (Thing t : small) if (mid < 0) mid = t.at.centerY();
        for (Thing t : all) top = Math.min(top, t.at.top);
        float first;
        if (mid >= 0) {
            float over = mid - line / 2;
            first = over - (float) Math.floor(Math.max(0, over - high * 0.025f) / line) * line;
        } else {
            first = top;
        }
        int rows = Math.max(1, Math.round((foot - first) / line));
        for (Thing t : all) rows = Math.max(rows, Math.round((t.at.bottom - first) / line));
        Log.i("NewUI", "the old grid: " + columns + " x " + rows);
        Store s = new Store(this, Math.max(4, Math.min(6, columns)), Math.max(5, Math.min(8, rows)));
        List<Store.Item> rest = new ArrayList<>();
        for (List<Thing> p : pages) {
            Store.Item[] page = new Store.Item[s.places(s.pages.size())];
            for (Thing t : p) {
                Store.Item i = item(t);
                if (i == null) continue;
                int col, row;
                if (t.large) {
                    i.w = Math.max(1, Math.min(s.columns, Math.round(t.at.width() / step + 0.12f)));
                    i.h = Math.max(1, Math.min(s.rows, Math.round(t.at.height() / line + 0.12f)));
                    col = Math.round((t.at.centerX() - left) / step - i.w / 2f);
                    row = Math.round((t.at.centerY() - first) / line - i.h / 2f);
                } else {
                    col = (int) Math.floor((t.at.centerX() - left) / step);
                    row = (int) Math.floor((t.at.centerY() - first) / line);
                }
                int place = Math.max(0, Math.min(s.rows - i.h, row)) * s.columns + Math.max(0, Math.min(s.columns - i.w, col));
                if (s.free(page, place, i.w, i.h, null)) page[place] = i;
                else rest.add(i);
            }
            s.pages.add(page);
        }
        if (s.pages.isEmpty()) s.pages.add(new Store.Item[s.places(0)]);
        for (Store.Item i : rest) s.add(i);
        dock.sort((a, b) -> Integer.compare(a.at.left, b.at.left));
        for (Thing t : dock) {
            Store.Item i = item(t);
            if (i != null && s.dock.size() < Store.DOCK) s.dock.add(i);
        }
        return s;
    }

    private Store.Item item(Thing t) {
        if (t.app != null) return new Store.Item(t.app);
        if (t.folder != null) return t.in.isEmpty() ? null : t.in.size() == 1 ? new Store.Item(t.in.get(0)) : new Store.Item(t.folder, t.in);
        if (!t.large) return null;
        Store.Item i = new Store.Item("hole", 0, 1, 1);
        AppWidgetProviderInfo is = provider(t);
        if (is != null) i.provider = is.provider.flattenToString();
        Log.i("NewUI", "the widget \"" + t.label + "\" is " + i.provider);
        return i;
    }

    /** Which widget it is: of that app, called so, and most like it in shape. */
    private AppWidgetProviderInfo provider(Thing t) {
        AppWidgetProviderInfo best = null;
        double most = 0;
        float density = getResources().getDisplayMetrics().density;
        for (AppWidgetProviderInfo i : AppWidgetManager.getInstance(this).getInstalledProviders()) {
            if ((i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0) continue;
            String name = said(i.loadLabel(getPackageManager())), of = i.provider.getPackageName();
            double score = 0;
            if (of.equals(t.widget)) score += 10;
            if (!name.isEmpty() && name.equalsIgnoreCase(t.label)) score += 8;
            else if (!name.isEmpty() && !t.label.isEmpty() && (t.label.toLowerCase(Locale.getDefault()).contains(name.toLowerCase(Locale.getDefault())))) score += 4;
            if (score < 8) continue;
            double w = i.minWidth, h = i.minHeight;
            score += 1.5 / (1 + Math.abs(t.at.width() - w) / (60 * density) + Math.abs(t.at.height() - h) / (60 * density));
            if (score > most) {
                most = score;
                best = i;
            }
        }
        return best;
    }
}
