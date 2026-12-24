package com.example.ioshome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A home screen that opens iDroid.
 *
 * Home once: iDroid. Home twice quickly: the list of Android apps.
 * If iDroid closes or crashes, the list shows; it never reopens iDroid by itself,
 * so a crash cannot turn into an endless loop that locks you out of the phone.
 */
public class HomeActivity extends Activity {
    static final String IDROID = "dev.idroid.panel";
    static final long DOUBLE_PRESS_MS = 2000;

    /** One row of the app list. */
    static final class App {
        final String name;
        final String pkg;
        App(String name, String pkg) { this.name = name; this.pkg = pkg; }
        @Override public String toString() { return name; }
    }

    private final List<App> apps = new ArrayList<>();
    private ArrayAdapter<App> adapter;
    private long lastHome = -DOUBLE_PRESS_MS;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);

        Button open = new Button(this);
        open.setText("Open iOS");
        open.setOnClickListener(v -> openIdroid());
        root.addView(open);

        Button change = new Button(this);
        change.setText("Change home app");
        change.setOnClickListener(v -> start(new Intent(Settings.ACTION_HOME_SETTINGS)));
        root.addView(change);

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, apps);
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, i, id) -> openApp(apps.get(i).pkg));
        list.setOnItemLongClickListener((parent, view, i, id) -> {
            showMenu(apps.get(i));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        if (saved == null) homePressed(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        homePressed(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadApps();
    }

    /** Home with nothing behind it: stay on the list. */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { }

    private void homePressed(Intent intent) {
        // Opened from an app icon rather than Home: show the list.
        if (intent == null || !intent.hasCategory(Intent.CATEGORY_HOME)) return;
        long now = SystemClock.elapsedRealtime();
        boolean twice = now - lastHome < DOUBLE_PRESS_MS;
        lastHome = twice ? -DOUBLE_PRESS_MS : now;
        if (!twice) openIdroid();
    }

    private void openIdroid() {
        if (getPackageManager().getLaunchIntentForPackage(IDROID) == null) {
            Toast.makeText(this, "Install iDroid first", Toast.LENGTH_LONG).show();
            return;
        }
        openApp(IDROID);
    }

    private void openApp(String pkg) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent != null) start(intent);
    }

    private void start(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "Could not open that", Toast.LENGTH_LONG).show();
        }
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        apps.clear();
        for (ResolveInfo r : pm.queryIntentActivities(query, 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            apps.add(new App(r.loadLabel(pm).toString(), r.activityInfo.packageName));
        }
        Collections.sort(apps, (a, b) -> a.name.compareToIgnoreCase(b.name));
        adapter.notifyDataSetChanged();
    }

    /** Long press: the app's own shortcuts (iDroid's Settings is one) and App info. */
    private void showMenu(App app) {
        LauncherApps launcher = getSystemService(LauncherApps.class);
        List<ShortcutInfo> shortcuts = new ArrayList<>();
        try {
            // Android allows this only while this app is the default home app.
            if (launcher.hasShortcutHostPermission()) {
                List<ShortcutInfo> found = launcher.getShortcuts(
                        new LauncherApps.ShortcutQuery().setPackage(app.pkg).setQueryFlags(
                                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                                        | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC),
                        Process.myUserHandle());
                if (found != null) shortcuts.addAll(found);
            }
        } catch (IllegalStateException | SecurityException e) {
            shortcuts.clear();
        }
        CharSequence[] labels = new CharSequence[shortcuts.size() + 1];
        for (int i = 0; i < shortcuts.size(); i++) labels[i] = shortcuts.get(i).getShortLabel();
        labels[shortcuts.size()] = "App info";
        new AlertDialog.Builder(this).setTitle(app.name).setItems(labels, (dialog, i) -> {
            if (i == shortcuts.size()) {
                start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", app.pkg, null)));
                return;
            }
            try {
                launcher.startShortcut(shortcuts.get(i), null, null);
            } catch (ActivityNotFoundException | IllegalStateException | SecurityException e) {
                Toast.makeText(this, "Could not open that", Toast.LENGTH_LONG).show();
            }
        }).show();
    }
}
