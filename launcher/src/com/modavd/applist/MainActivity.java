package com.modavd.applist;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A small HOME activity whose only screen is a grid of every launchable app, sorted by name. */
public final class MainActivity extends Activity {
    private static final String DUSK_WALLPAPER_ID = "duskWallpaperId";
    private final List<AppEntry> apps = new ArrayList<>();
    private AppAdapter adapter;
    private GridView grid;
    private Dusk dusk;

    private final BroadcastReceiver wallpaperChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateBackdrop(); }
    };

    private final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { reload(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        FrameLayout home = new FrameLayout(this);
        home.setFitsSystemWindows(true);
        dusk = new Dusk(this);
        home.addView(dusk);
        grid = new GridView(this);
        grid.setColumnWidth(dp(112));
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(8));
        grid.setPadding(dp(8), dp(16), dp(8), dp(16));
        grid.setClipToPadding(false);
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> launch(apps.get(position)));
        grid.setOnItemLongClickListener((parent, view, position, id) -> {
            chooseBackdrop();
            return true;
        });
        // GridView only dispatches item long clicks. Also handle the space below the last row.
        GestureDetector emptySpace = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public void onLongPress(MotionEvent e) {
                if (grid.pointToPosition((int) e.getX(), (int) e.getY()) == GridView.INVALID_POSITION) {
                    chooseBackdrop();
                }
            }
        });
        grid.setOnTouchListener((v, event) -> {
            emptySpace.onTouchEvent(event);
            return false;
        });
        home.addView(grid);
        setContentView(home);

        registerReceiver(packagesChanged, packageFilter());
        registerReceiver(wallpaperChanged, new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED));
        reload();
    }

    @Override protected void onResume() {
        super.onResume();
        updateBackdrop();
    }

    private int wallpaperId() {
        return WallpaperManager.getInstance(this).getWallpaperId(WallpaperManager.FLAG_SYSTEM);
    }

    // Remember the HOME wallpaper ID behind the mountains. A new one, even while the launcher was stopped,
    // means the user picked a wallpaper in Android. Never read or replace the wallpaper image itself.
    private void updateBackdrop() {
        int id = wallpaperId();
        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        if (!prefs.contains(DUSK_WALLPAPER_ID)) {
            prefs.edit().putInt(DUSK_WALLPAPER_ID, id).apply();
        }
        boolean mountains = prefs.getInt(DUSK_WALLPAPER_ID, 0) == id;
        dusk.setVisibility(mountains ? View.VISIBLE : View.GONE);
        grid.setBackgroundColor(mountains ? Color.TRANSPARENT : 0x48000000);
        getWindow().setFlags(mountains ? 0 : WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER,
                WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
    }

    private void chooseBackdrop() {
        boolean zh = getResources().getConfiguration().getLocales().get(0).getLanguage().equals("zh");
        boolean mountains = dusk.getVisibility() == View.VISIBLE;
        String toggle = mountains ? (zh ? "显示当前系统壁纸" : "Show current wallpaper")
                : (zh ? "恢复山景背景" : "Restore mountain backdrop");
        new AlertDialog.Builder(this)
                .setTitle(zh ? "桌面背景" : "Home screen background")
                .setItems(new String[] { zh ? "更换系统壁纸…" : "Change wallpaper…", toggle }, (dialog, which) -> {
                    if (which == 0) {
                        if (!openPicker("android.settings.WALLPAPER_SETTINGS")
                                && !openPicker(Intent.ACTION_SET_WALLPAPER)) {
                            Toast.makeText(this, zh ? "找不到系统壁纸设置" : "Wallpaper settings unavailable",
                                    Toast.LENGTH_SHORT).show();
                        }
                    } else {
                        getPreferences(MODE_PRIVATE).edit().putInt(DUSK_WALLPAPER_ID,
                                mountains ? 0 : wallpaperId()).apply();
                        updateBackdrop();
                    }
                }).show();
    }

    private boolean openPicker(String action) {
        try {
            startActivity(new Intent(action));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private IntentFilter packageFilter() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        return filter;
    }

    private void launch(AppEntry entry) {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        intent.setClassName(entry.info.activityInfo.packageName, entry.info.activityInfo.name);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        startActivity(intent);
    }

    private void reload() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(main, 0);
        apps.clear();
        for (ResolveInfo info : found) {
            if (!info.activityInfo.packageName.equals(getPackageName())) apps.add(new AppEntry(info, pm));
        }
        Collator collator = Collator.getInstance();
        Collections.sort(apps, (a, b) -> collator.compare(a.label, b.label));
        adapter.notifyDataSetChanged();
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // HOME pressed while already home: back to the top of the grid.
        if (grid != null) grid.setSelection(0);
    }

    @Override public void onBackPressed() {
        // The app grid is the HOME screen and cannot be closed with Back.
    }

    @Override protected void onDestroy() {
        unregisterReceiver(wallpaperChanged);
        unregisterReceiver(packagesChanged);
        super.onDestroy();
    }

    private static final class AppEntry {
        final ResolveInfo info;
        final String label;
        final Drawable icon;
        AppEntry(ResolveInfo info, PackageManager pm) {
            this.info = info;
            CharSequence loaded = info.loadLabel(pm);
            this.label = loaded == null ? info.activityInfo.packageName : loaded.toString();
            this.icon = info.loadIcon(pm);
        }
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int position) { return apps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            LinearLayout cell;
            if (convert == null) {
                cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(4), dp(8), dp(4), dp(8));
                cell.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                cell.addView(new ImageView(MainActivity.this), new LinearLayout.LayoutParams(dp(56), dp(56)));
                TextView label = new TextView(MainActivity.this);
                label.setTextColor(Color.WHITE);
                label.setShadowLayer(dp(2), 0, dp(1), 0xCC101024);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                label.setGravity(Gravity.CENTER_HORIZONTAL);
                label.setMaxLines(2);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setPadding(0, dp(6), 0, 0);
                cell.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                cell = (LinearLayout) convert;
            }
            AppEntry entry = apps.get(position);
            ((ImageView) cell.getChildAt(0)).setImageDrawable(entry.icon);
            ((TextView) cell.getChildAt(1)).setText(entry.label);
            return cell;
        }
    }
}
