package com.modavd.applist;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A small HOME activity whose only screen is a grid of every launchable app, with custom drag-and-drop order. */
public final class MainActivity extends Activity {
    private static final String DUSK_WALLPAPER_ID = "duskWallpaperId";
    private static final String APP_ORDER = "appOrder";
    private final List<AppEntry> apps = new ArrayList<>();
    private AppAdapter adapter;
    private FrameLayout root;
    private FrameLayout home;
    private GridView grid;
    private Dusk dusk;

    private int touchSlop;
    private boolean gridTouchActive;
    private long gridConfirmDownTime = -1L;
    private int pendingLongPressPosition = AdapterView.INVALID_POSITION;
    private float dragStartX;
    private float dragStartY;
    private float lastTouchX;
    private float lastTouchY;
    private FrameLayout menuOverlay;
    private View menuCard;
    private LinearLayout menuItems;
    private View menuAnchor;
    private int menuAnchorPosition = AdapterView.INVALID_POSITION;
    private boolean menuBelow;

    private static final long REORDER_DWELL_MS = 35L;
    private boolean isDragging;
    private int draggingPosition = AdapterView.INVALID_POSITION;
    private int hiddenPosition = AdapterView.INVALID_POSITION;
    private int pendingTargetPosition = AdapterView.INVALID_POSITION;
    private List<AppEntry> preDragApps;
    private int preDragPosition = AdapterView.INVALID_POSITION;
    private View dragView;
    private int dragViewWidth;
    private int dragViewHeight;
    private View dropPlaceholder;
    private float grabOffsetX;
    private float grabOffsetY;
    private int autoScrollVelocity;
    private final PathInterpolator easeOut = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private final Runnable pendingReorderRunnable = () -> {
        int target = pendingTargetPosition;
        pendingTargetPosition = AdapterView.INVALID_POSITION;
        if (isDragging
                && draggingPosition != AdapterView.INVALID_POSITION
                && target != AdapterView.INVALID_POSITION
                && target != draggingPosition
                && target < apps.size()) {
            commitReorder(target);
        }
    };

    private final Runnable autoScrollRunnable = new Runnable() {
        @Override public void run() {
            if (!isDragging || draggingPosition == AdapterView.INVALID_POSITION || autoScrollVelocity == 0) {
                return;
            }
            if (grid.canScrollList(autoScrollVelocity)) {
                grid.scrollListBy(autoScrollVelocity);
                reorderAt(lastTouchX, lastTouchY);
                grid.postOnAnimation(this);
            } else {
                autoScrollVelocity = 0;
            }
        }
    };

    private final BroadcastReceiver wallpaperChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateBackdrop(); }
    };

    private final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { reload(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        root = new FrameLayout(this);
        dusk = new Dusk(this);
        root.addView(dusk);
        home = new FrameLayout(this);
        home.setFitsSystemWindows(true);
        root.addView(home);
        grid = new GridView(this);
        grid.setColumnWidth(dp(112));
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(8));
        grid.setPadding(dp(8), dp(16), dp(8), dp(16));
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        grid.setSelector(createGridSelector());
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> launch(apps.get(position)));
        grid.setOnItemLongClickListener((parent, view, position, id) -> {
            // Mouse presses reach the same grid touch listener outside Android's touch mode.
            boolean fromPointer = gridTouchActive;
            showAppMenu(apps.get(position), view, position, !fromPointer);
            if (fromPointer) {
                pendingLongPressPosition = position;
                dragStartX = lastTouchX;
                dragStartY = lastTouchY;
            }
            return true;
        });
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) {
                if (menuOverlay != null && state != SCROLL_STATE_IDLE) dismissAppMenu(false);
            }

            @Override public void onScroll(AbsListView view, int firstVisible, int visibleCount, int totalCount) {}
        });
        // GridView only dispatches item long clicks. Also handle empty space and drag-to-reorder.
        GestureDetector emptySpace = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public void onLongPress(MotionEvent e) {
                if (pendingLongPressPosition == AdapterView.INVALID_POSITION
                        && !isDragging
                        && grid.pointToPosition((int) e.getX(), (int) e.getY()) == GridView.INVALID_POSITION) {
                    chooseBackdrop();
                }
            }
        });
        grid.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                gridTouchActive = true;
                pendingLongPressPosition = AdapterView.INVALID_POSITION;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                gridTouchActive = false;
            }
            lastTouchX = event.getX();
            lastTouchY = event.getY();
            if (handleDragTouch(event)) {
                return true;
            }
            emptySpace.onTouchEvent(event);
            return false;
        });
        home.addView(grid);
        setContentView(root);

        registerReceiver(packagesChanged, packageFilter());
        registerReceiver(wallpaperChanged, new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED));
        reload();
    }

    @Override protected void onResume() {
        super.onResume();
        updateBackdrop();
    }

    @Override protected void onPause() {
        gridTouchActive = false;
        gridConfirmDownTime = -1L;
        dismissAppMenu(false);
        finishDrag(false, false);
        super.onPause();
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
        root.setBackgroundColor(mountains ? Color.TRANSPARENT : 0x48000000);
    }

    private boolean isZh() {
        return getResources().getConfiguration().getLocales().get(0).getLanguage().equals("zh");
    }

    private void chooseBackdrop() {
        boolean zh = isZh();
        boolean mountains = dusk.getVisibility() == View.VISIBLE;
        String toggle = mountains ? (zh ? "显示当前系统壁纸" : "Show current wallpaper")
                : (zh ? "恢复山景背景" : "Restore mountain backdrop");
        new AlertDialog.Builder(this)
                .setTitle(zh ? "桌面背景" : "Home screen background")
                .setItems(new String[] { zh ? "更换系统壁纸…" : "Change wallpaper…", toggle }, (dialog, which) -> {
                    if (which == 0) {
                        if (!startActivitySafely(new Intent("android.settings.WALLPAPER_SETTINGS"))
                                && !startActivitySafely(new Intent(Intent.ACTION_SET_WALLPAPER))) {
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

    private boolean startActivitySafely(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private void dismissAppMenu(boolean animate) {
        dismissAppMenu(animate, true);
    }

    private void dismissAppMenu(boolean animate, boolean restoreAnchor) {
        pendingLongPressPosition = AdapterView.INVALID_POSITION;
        menuAnchorPosition = AdapterView.INVALID_POSITION;
        if (menuAnchor != null) {
            menuAnchor.animate().cancel();
            if (restoreAnchor) {
                if (animate) {
                    menuAnchor.animate().scaleX(1f).scaleY(1f).setDuration(140).setInterpolator(easeOut).start();
                } else {
                    menuAnchor.setScaleX(1f);
                    menuAnchor.setScaleY(1f);
                }
            } else {
                menuAnchor.setScaleX(1f);
                menuAnchor.setScaleY(1f);
            }
            menuAnchor = null;
        }
        final FrameLayout overlay = menuOverlay;
        final View card = menuCard;
        menuOverlay = null;
        menuCard = null;
        menuItems = null;
        if (overlay == null) return;
        if (card != null && card.hasFocus() && !grid.isInTouchMode()) grid.requestFocus();
        if (!animate || card == null) {
            home.removeView(overlay);
            return;
        }
        overlay.setClickable(false);
        card.animate().cancel();
        card.animate()
                .alpha(0f)
                .scaleX(0.90f)
                .scaleY(0.90f)
                .translationY(menuBelow ? -dp(4) : dp(4))
                .setDuration(restoreAnchor ? 110 : 85)
                .setInterpolator(easeOut)
                .withEndAction(() -> home.removeView(overlay))
                .start();
    }

    private View createCaret(int color, boolean pointUp) {
        return new View(this) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();

            @Override protected void onDraw(Canvas canvas) {
                float w = getWidth();
                float h = getHeight();
                path.reset();
                if (pointUp) {
                    path.moveTo(0f, h);
                    path.lineTo(w * 0.5f, 0f);
                    path.lineTo(w, h);
                } else {
                    path.moveTo(0f, 0f);
                    path.lineTo(w * 0.5f, h);
                    path.lineTo(w, 0f);
                }
                path.close();
                paint.setColor(color);
                canvas.drawPath(path, paint);
            }
        };
    }

    private void showAppMenu(AppEntry entry, View anchor, int position, boolean focusMenu) {
        dismissAppMenu(false);
        boolean zh = isZh();
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int bgColor = night ? 0xF528292E : 0xFAFFFFFF;
        int textColor = night ? 0xFFF1F3F4 : 0xFF1F1F1F;

        String packageName = entry.info.activityInfo.packageName;
        LauncherApps launcherApps = (LauncherApps) getSystemService(LAUNCHER_APPS_SERVICE);
        List<ShortcutInfo> shortcuts = loadShortcuts(launcherApps, entry);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(0, dp(6), 0, dp(6));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(bgColor);
        cardBg.setCornerRadius(dp(16));
        card.setBackground(cardBg);
        card.setElevation(dp(8));

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        card.addView(scroll);

        int densityDpi = getResources().getDisplayMetrics().densityDpi;
        for (ShortcutInfo shortcut : shortcuts) {
            CharSequence label = shortcut.getLongLabel();
            if (TextUtils.isEmpty(label)) label = shortcut.getShortLabel();
            if (TextUtils.isEmpty(label)) label = shortcut.getId();
            Drawable icon = launcherApps.getShortcutIconDrawable(shortcut, densityDpi);
            addMenuRow(list, icon, label, textColor, () -> {
                dismissAppMenu(true);
                launchShortcut(launcherApps, shortcut, anchor);
            });
        }
        if (!shortcuts.isEmpty()) {
            list.addView(createDivider());
        }

        addMenuRow(list, getDrawable(android.R.drawable.ic_menu_info_details),
                zh ? "应用信息" : "App info", textColor, () -> {
                    dismissAppMenu(true);
                    openAppInfo(packageName);
                });

        if (canUninstall(entry)) {
            addMenuRow(list, getDrawable(android.R.drawable.ic_menu_delete),
                    zh ? "卸载" : "Uninstall", textColor, () -> {
                        dismissAppMenu(true);
                        uninstallApp(packageName);
                    });
        }

        int homeW = home.getWidth() - home.getPaddingLeft() - home.getPaddingRight();
        int homeH = home.getHeight() - home.getPaddingTop() - home.getPaddingBottom();
        int popupW = dp(220);
        int margin = dp(12);

        int[] anchorLoc = new int[2];
        int[] homeLoc = new int[2];
        anchor.getLocationInWindow(anchorLoc);
        home.getLocationInWindow(homeLoc);
        int anchorLeft = anchorLoc[0] - homeLoc[0] - home.getPaddingLeft();
        int anchorTop = anchorLoc[1] - homeLoc[1] - home.getPaddingTop();
        int anchorCenterX = anchorLeft + anchor.getWidth() / 2;

        int x = anchorCenterX - popupW / 2;
        x = Math.max(margin, Math.min(x, Math.max(margin, homeW - popupW - margin)));

        int caretW = dp(16);
        int caretH = dp(8);
        int yBelow = anchorTop + anchor.getHeight();
        int spaceBelow = Math.max(0, (homeH - margin) - (yBelow + caretH));
        int spaceAbove = Math.max(0, (anchorTop - margin) - caretH);
        int maxAvailable = Math.max(spaceBelow, spaceAbove);

        card.measure(
                View.MeasureSpec.makeMeasureSpec(popupW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxAvailable, View.MeasureSpec.AT_MOST));
        int desiredCardH = card.getMeasuredHeight();
        boolean below = desiredCardH <= spaceBelow
                || (desiredCardH > spaceAbove && spaceBelow >= spaceAbove);
        int sideMaxH = below ? spaceBelow : spaceAbove;
        int cardH = Math.min(desiredCardH, sideMaxH);
        if (desiredCardH > sideMaxH) {
            card.measure(
                    View.MeasureSpec.makeMeasureSpec(popupW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(cardH, View.MeasureSpec.EXACTLY));
        }
        int y = below ? yBelow : (anchorTop - cardH - caretH);
        int maxY = Math.max(margin, homeH - margin - (cardH + caretH));
        y = Math.max(margin, Math.min(y, maxY));

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setClipChildren(false);
        wrapper.setClipToPadding(false);

        View caret = createCaret(bgColor, below);
        caret.setElevation(dp(8));
        LinearLayout.LayoutParams caretLp = new LinearLayout.LayoutParams(caretW, caretH);
        int caretLeft = Math.max(dp(16), Math.min(anchorCenterX - x - caretW / 2, popupW - caretW - dp(16)));
        caretLp.leftMargin = caretLeft;

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(popupW, cardH);
        if (below) {
            caretLp.bottomMargin = -dp(1);
            wrapper.addView(caret, caretLp);
            wrapper.addView(card, cardLp);
        } else {
            caretLp.topMargin = -dp(1);
            wrapper.addView(card, cardLp);
            wrapper.addView(caret, caretLp);
        }

        FrameLayout overlay = new FrameLayout(this);
        overlay.setClickable(true);
        overlay.setOnClickListener(v -> dismissAppMenu(true));
        FrameLayout.LayoutParams wrapperLp = new FrameLayout.LayoutParams(popupW, cardH + caretH);
        wrapperLp.leftMargin = x;
        wrapperLp.topMargin = y;
        overlay.addView(wrapper, wrapperLp);
        home.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        menuOverlay = overlay;
        menuCard = wrapper;
        menuItems = list;
        menuAnchor = anchor;
        menuAnchorPosition = position;
        menuBelow = below;
        if (focusMenu) list.getChildAt(0).requestFocus();

        anchor.animate().scaleX(1.08f).scaleY(1.08f).setDuration(150).setInterpolator(easeOut).start();

        wrapper.setPivotX(caretLeft + caretW * 0.5f);
        wrapper.setPivotY(below ? 0f : (cardH + caretH));
        wrapper.setAlpha(0f);
        wrapper.setScaleX(0.84f);
        wrapper.setScaleY(0.84f);
        wrapper.setTranslationY(below ? -dp(6) : dp(6));
        wrapper.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(170)
                .setInterpolator(easeOut)
                .start();
    }

    private View createDivider() {
        View divider = new View(this);
        divider.setBackgroundColor(0x26888888);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        divider.setLayoutParams(lp);
        return divider;
    }

    private void addMenuRow(LinearLayout parent, Drawable icon, CharSequence label, int textColor, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        row.setMinimumHeight(dp(44));
        TypedValue outValue = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)) {
            row.setBackgroundResource(outValue.resourceId);
        }
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onClick.run());

        ImageView iconView = new ImageView(this);
        if (icon != null) iconView.setImageDrawable(icon);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        iconLp.setMarginEnd(dp(14));
        row.addView(iconView, iconLp);

        TextView textView = new TextView(this);
        textView.setText(label);
        textView.setTextColor(textColor);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        textView.setMaxLines(1);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(textView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        parent.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private List<ShortcutInfo> loadShortcuts(LauncherApps launcherApps, AppEntry entry) {
        if (launcherApps == null || !launcherApps.hasShortcutHostPermission()) {
            return Collections.emptyList();
        }
        LauncherApps.ShortcutQuery query = new LauncherApps.ShortcutQuery();
        query.setPackage(entry.info.activityInfo.packageName);
        query.setActivity(new ComponentName(entry.info.activityInfo.packageName, entry.info.activityInfo.name));
        query.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
        try {
            List<ShortcutInfo> list = launcherApps.getShortcuts(query, Process.myUserHandle());
            if (list == null || list.isEmpty()) return Collections.emptyList();
            List<ShortcutInfo> enabled = new ArrayList<>();
            for (ShortcutInfo s : list) {
                if (s.isEnabled()) enabled.add(s);
            }
            Collections.sort(enabled, (a, b) -> {
                if (a.isDeclaredInManifest() != b.isDeclaredInManifest()) {
                    return a.isDeclaredInManifest() ? -1 : 1;
                }
                return Integer.compare(a.getRank(), b.getRank());
            });
            return enabled;
        } catch (SecurityException | IllegalStateException e) {
            return Collections.emptyList();
        }
    }

    private void launchShortcut(LauncherApps launcherApps, ShortcutInfo shortcut, View anchor) {
        if (launcherApps == null) return;
        Rect bounds = null;
        if (anchor != null) {
            int[] loc = new int[2];
            anchor.getLocationOnScreen(loc);
            bounds = new Rect(loc[0], loc[1], loc[0] + anchor.getWidth(), loc[1] + anchor.getHeight());
        }
        try {
            launcherApps.startShortcut(shortcut, bounds, null);
        } catch (ActivityNotFoundException | IllegalStateException | SecurityException e) {
            Toast.makeText(this, isZh() ? "无法打开快捷方式" : "Shortcut unavailable",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private boolean canUninstall(AppEntry entry) {
        ApplicationInfo appInfo = entry.info.activityInfo.applicationInfo;
        boolean isSystem = (appInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean isUpdatedSystem = (appInfo.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        return !isSystem || isUpdatedSystem;
    }

    private void openAppInfo(String packageName) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", packageName, null));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!startActivitySafely(intent)) {
            Toast.makeText(this, isZh() ? "无法打开应用信息" : "App info unavailable",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void uninstallApp(String packageName) {
        Intent intent = new Intent(Intent.ACTION_DELETE);
        intent.setData(Uri.fromParts("package", packageName, null));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!startActivitySafely(intent)) {
            Toast.makeText(this, isZh() ? "无法卸载此应用" : "Cannot uninstall app",
                    Toast.LENGTH_SHORT).show();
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

    private void moveAppMenuFocus(int step) {
        LinearLayout items = menuItems;
        View current = items.getFocusedChild();
        int i = current == null ? (step > 0 ? 0 : items.getChildCount() - 1)
                : items.indexOfChild(current) + step;
        for (; i >= 0 && i < items.getChildCount(); i += step) {
            View row = items.getChildAt(i);
            if (row.isFocusable() && row.requestFocus()) return;
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (menuItems != null && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            // Gate both halves; focus can move only inside the vertical list, skipping its divider.
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (code == KeyEvent.KEYCODE_DPAD_UP) moveAppMenuFocus(-1);
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) moveAppMenuFocus(1);
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            boolean openingKey = gridConfirmDownTime == event.getDownTime();
            if (event.getAction() == KeyEvent.ACTION_UP && openingKey) {
                gridConfirmDownTime = -1L;
            }
            if (menuOverlay != null) {
                // The key which opened the menu must not also select its first action.
                // A fresh confirm is only delivered to a focused menu row, never to the grid.
                if (openingKey || !menuCard.hasFocus()) return true;
            } else if (event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getRepeatCount() == 0 && grid.hasFocus()) {
                gridConfirmDownTime = event.getDownTime();
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (menuOverlay != null && event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            dismissAppMenu(false);
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    private void cancelGridTouch(MotionEvent source) {
        MotionEvent cancel = MotionEvent.obtain(source);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        grid.onTouchEvent(cancel);
        cancel.recycle();
    }

    private boolean handleDragTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (pendingLongPressPosition == AdapterView.INVALID_POSITION && !isDragging) {
            return false;
        }
        switch (action) {
            case MotionEvent.ACTION_MOVE:
                if (!isDragging) {
                    if (Math.hypot(event.getX() - dragStartX, event.getY() - dragStartY) > touchSlop) {
                        int pos = pendingLongPressPosition;
                        pendingLongPressPosition = AdapterView.INVALID_POSITION;
                        dismissAppMenu(true, false);
                        cancelGridTouch(event);
                        startDrag(pos, event.getX(), event.getY());
                    }
                    return true;
                }
                updateDragPosition(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_UP:
                if (pendingLongPressPosition != AdapterView.INVALID_POSITION) {
                    pendingLongPressPosition = AdapterView.INVALID_POSITION;
                    cancelGridTouch(event);
                    return true;
                }
                // A short final move may still be waiting for the dwell callback.
                reorderAt(event.getX(), event.getY());
                grid.removeCallbacks(pendingReorderRunnable);
                pendingReorderRunnable.run();
                finishDrag(true, true);
                return true;
            case MotionEvent.ACTION_CANCEL:
                pendingLongPressPosition = AdapterView.INVALID_POSITION;
                if (isDragging) {
                    finishDrag(false, true);
                }
                return true;
            default:
                return true;
        }
    }

    private float gridOffsetX() {
        return grid.getLeft() - home.getPaddingLeft();
    }

    private float gridOffsetY() {
        return grid.getTop() - home.getPaddingTop();
    }

    private Drawable createGridSelector() {
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(0x2EFFFFFF);
        focused.setStroke(dp(1), 0x80FFFFFF);
        focused.setCornerRadius(dp(16));

        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0x4DFFFFFF);
        pressed.setStroke(dp(1), 0xA6FFFFFF);
        pressed.setCornerRadius(dp(16));

        StateListDrawable selector = new StateListDrawable();
        selector.addState(
                new int[] { android.R.attr.state_pressed, android.R.attr.state_enabled },
                pressed);
        selector.addState(
                new int[] { android.R.attr.state_focused, android.R.attr.state_enabled },
                focused);
        selector.addState(new int[0], new ColorDrawable(Color.TRANSPARENT));
        return selector;
    }

    private View createDropPlaceholder() {
        View v = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x18FFFFFF);
        bg.setStroke(dp(1), 0x38FFFFFF);
        bg.setCornerRadius(dp(18));
        v.setBackground(bg);
        return v;
    }

    private float placeholderX(View slotCell) {
        return gridOffsetX() + slotCell.getLeft() + (slotCell.getWidth() - dp(58)) * 0.5f;
    }

    private float placeholderY(View slotCell) {
        return gridOffsetY() + slotCell.getTop() + dp(7);
    }

    private void startDrag(int position, float x, float y) {
        if (position < 0 || position >= apps.size()) return;
        grid.removeCallbacks(pendingReorderRunnable);
        pendingTargetPosition = AdapterView.INVALID_POSITION;
        if (dragView != null) {
            dragView.animate().cancel();
            home.removeView(dragView);
            dragView = null;
        }
        if (dropPlaceholder != null) {
            dropPlaceholder.animate().cancel();
            home.removeView(dropPlaceholder);
            dropPlaceholder = null;
        }
        if (hiddenPosition != AdapterView.INVALID_POSITION) {
            View prevHidden = grid.getChildAt(hiddenPosition - grid.getFirstVisiblePosition());
            if (prevHidden != null) prevHidden.setVisibility(View.VISIBLE);
            hiddenPosition = AdapterView.INVALID_POSITION;
        }
        View cell = grid.getChildAt(position - grid.getFirstVisiblePosition());
        if (cell == null) return;

        dragViewWidth = cell.getWidth();
        dragViewHeight = cell.getHeight();
        grabOffsetX = dragStartX - cell.getLeft();
        grabOffsetY = dragStartY - cell.getTop();

        View placeholder = createDropPlaceholder();
        int phSize = dp(58);
        FrameLayout.LayoutParams phLp = new FrameLayout.LayoutParams(phSize, phSize);
        placeholder.setPivotX(phSize * 0.5f);
        placeholder.setPivotY(phSize * 0.5f);
        placeholder.setTranslationX(placeholderX(cell));
        placeholder.setTranslationY(placeholderY(cell));
        placeholder.setAlpha(0f);
        placeholder.setScaleX(0.88f);
        placeholder.setScaleY(0.88f);
        home.addView(placeholder, phLp);
        dropPlaceholder = placeholder;
        placeholder.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150)
                .setInterpolator(easeOut)
                .start();

        LinearLayout floating = createAppCell();
        bindAppCell(floating, apps.get(position));
        floating.setPivotX(dragViewWidth * 0.5f);
        floating.setPivotY(dragViewHeight * 0.5f);
        floating.setAlpha(1f);
        floating.setScaleX(1.08f);
        floating.setScaleY(1.08f);
        floating.setZ(dp(14));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dragViewWidth, dragViewHeight);
        home.addView(floating, lp);
        dragView = floating;
        floating.animate()
                .scaleX(1.14f)
                .scaleY(1.14f)
                .alpha(0.95f)
                .setDuration(120)
                .setInterpolator(easeOut)
                .start();

        isDragging = true;
        preDragApps = new ArrayList<>(apps);
        preDragPosition = position;
        draggingPosition = position;
        hiddenPosition = position;
        cell.setVisibility(View.INVISIBLE);
        updateDragPosition(x, y);
    }

    private void updateDragPosition(float x, float y) {
        if (dragView != null) {
            dragView.setTranslationX(gridOffsetX() + x - grabOffsetX);
            dragView.setTranslationY(gridOffsetY() + y - grabOffsetY);
        }
        reorderAt(x, y);
        updateAutoScroll(y);
    }

    private int findTargetSlot(float x, float y) {
        int childCount = grid.getChildCount();
        if (childCount == 0 || apps.isEmpty()) return AdapterView.INVALID_POSITION;

        float centerX = dragViewWidth > 0 ? (x - grabOffsetX + dragViewWidth * 0.5f) : x;
        float centerY = dragViewHeight > 0 ? (y - grabOffsetY + dragViewHeight * 0.5f) : y;
        int firstVisible = grid.getFirstVisiblePosition();

        for (int i = 0; i < childCount; i++) {
            int pos = firstVisible + i;
            if (pos >= apps.size()) break;
            View child = grid.getChildAt(i);
            float left = child.getLeft();
            float top = child.getTop();
            float w = child.getWidth();
            float h = child.getHeight();
            if (pos == draggingPosition) {
                if (centerX >= left && centerX <= left + w && centerY >= top && centerY <= top + h) {
                    return draggingPosition;
                }
                continue;
            }
            float slotCx = left + w * 0.5f;
            float slotCy = top + h * 0.5f;
            if (Math.abs(centerX - slotCx) <= w * 0.45f && Math.abs(centerY - slotCy) <= h * 0.45f) {
                return pos;
            }
        }

        // Allow dropping into trailing empty space after the last app to move it to the end.
        int lastVisible = firstVisible + childCount - 1;
        if (lastVisible == apps.size() - 1) {
            View last = grid.getChildAt(childCount - 1);
            if ((centerY >= last.getTop() && centerX > last.getRight() - last.getWidth() * 0.14f)
                    || centerY > last.getBottom()) {
                return apps.size() - 1;
            }
        }
        return AdapterView.INVALID_POSITION;
    }

    private void reorderAt(float x, float y) {
        if (draggingPosition == AdapterView.INVALID_POSITION) return;
        int candidate = findTargetSlot(x, y);
        if (candidate == AdapterView.INVALID_POSITION || candidate == draggingPosition) {
            if (pendingTargetPosition != AdapterView.INVALID_POSITION) {
                grid.removeCallbacks(pendingReorderRunnable);
                pendingTargetPosition = AdapterView.INVALID_POSITION;
            }
            return;
        }
        if (candidate != pendingTargetPosition) {
            pendingTargetPosition = candidate;
            grid.removeCallbacks(pendingReorderRunnable);
            grid.postDelayed(pendingReorderRunnable, REORDER_DWELL_MS);
        }
    }

    private void commitReorder(int target) {
        if (draggingPosition == AdapterView.INVALID_POSITION
                || target == AdapterView.INVALID_POSITION
                || target == draggingPosition
                || target >= apps.size()) {
            return;
        }
        Map<Object, float[]> oldPos = new HashMap<>();
        int count = grid.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = grid.getChildAt(i);
            Object tag = child.getTag();
            if (tag != null) {
                oldPos.put(tag, new float[] {
                        child.getLeft() + child.getTranslationX(),
                        child.getTop() + child.getTranslationY()
                });
            }
        }

        AppEntry moved = apps.remove(draggingPosition);
        apps.add(target, moved);
        draggingPosition = target;
        hiddenPosition = target;
        adapter.notifyDataSetChanged();

        final int newDragPos = target;
        grid.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                grid.getViewTreeObserver().removeOnPreDrawListener(this);
                int firstVisible = grid.getFirstVisiblePosition();
                int childCount = grid.getChildCount();
                for (int i = 0; i < childCount; i++) {
                    View child = grid.getChildAt(i);
                    int pos = firstVisible + i;
                    if (pos == newDragPos) {
                        if (dropPlaceholder != null) {
                            dropPlaceholder.animate()
                                    .translationX(placeholderX(child))
                                    .translationY(placeholderY(child))
                                    .setDuration(200)
                                    .setInterpolator(easeOut)
                                    .start();
                        }
                        continue;
                    }
                    float[] prev = oldPos.get(child.getTag());
                    if (prev != null) {
                        float dx = prev[0] - child.getLeft();
                        float dy = prev[1] - child.getTop();
                        if (Math.abs(dx) > 0.5f || Math.abs(dy) > 0.5f) {
                            child.animate().cancel();
                            child.setTranslationX(dx);
                            child.setTranslationY(dy);
                            child.animate()
                                    .translationX(0f)
                                    .translationY(0f)
                                    .setDuration(220)
                                    .setInterpolator(easeOut)
                                    .start();
                        }
                    }
                }
                return true;
            }
        });
    }

    private void updateAutoScroll(float y) {
        int edge = dp(56);
        int newVelocity = 0;
        if (y < edge && grid.canScrollList(-1)) {
            newVelocity = -dp(8);
        } else if (y > grid.getHeight() - edge && grid.canScrollList(1)) {
            newVelocity = dp(8);
        }
        if (newVelocity != 0 && autoScrollVelocity == 0) {
            autoScrollVelocity = newVelocity;
            grid.postOnAnimation(autoScrollRunnable);
        } else {
            autoScrollVelocity = newVelocity;
            if (newVelocity == 0) {
                grid.removeCallbacks(autoScrollRunnable);
            }
        }
    }

    private void finishDrag(boolean save, boolean animate) {
        autoScrollVelocity = 0;
        if (grid != null) {
            grid.removeCallbacks(autoScrollRunnable);
            grid.removeCallbacks(pendingReorderRunnable);
        }
        pendingTargetPosition = AdapterView.INVALID_POSITION;

        isDragging = false;
        int pos = draggingPosition;
        draggingPosition = AdapterView.INVALID_POSITION;

        boolean orderChanged = preDragApps != null && !apps.equals(preDragApps);
        boolean restoredOrder = false;
        if (!save && preDragApps != null) {
            if (pos != preDragPosition || !apps.equals(preDragApps)) {
                apps.clear();
                apps.addAll(preDragApps);
                pos = preDragPosition;
                hiddenPosition = pos;
                restoredOrder = true;
                adapter.notifyDataSetChanged();
            }
        }
        preDragApps = null;
        preDragPosition = AdapterView.INVALID_POSITION;

        if (pos == AdapterView.INVALID_POSITION && dragView == null && dropPlaceholder == null) return;

        boolean animateDrop = animate && !restoredOrder;

        final View placeholder = dropPlaceholder;
        dropPlaceholder = null;
        if (placeholder != null) {
            if (animateDrop) {
                placeholder.animate()
                        .alpha(0f)
                        .scaleX(0.86f)
                        .scaleY(0.86f)
                        .setDuration(150)
                        .setInterpolator(easeOut)
                        .withEndAction(() -> home.removeView(placeholder))
                        .start();
            } else {
                placeholder.animate().cancel();
                home.removeView(placeholder);
            }
        }

        View targetCell = (pos != AdapterView.INVALID_POSITION && grid != null)
                ? grid.getChildAt(pos - grid.getFirstVisiblePosition())
                : null;
        if (save && orderChanged && pos != AdapterView.INVALID_POSITION) {
            saveOrder();
        }

        if (animateDrop && dragView != null && targetCell != null) {
            final int targetPos = pos;
            final View floating = dragView;
            dragView = null;
            floating.animate()
                    .translationX(gridOffsetX() + targetCell.getLeft())
                    .translationY(gridOffsetY() + targetCell.getTop())
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(190)
                    .setInterpolator(easeOut)
                    .withEndAction(() -> {
                        if (hiddenPosition == targetPos) {
                            hiddenPosition = AdapterView.INVALID_POSITION;
                            View landed = grid.getChildAt(targetPos - grid.getFirstVisiblePosition());
                            if (landed != null) {
                                landed.setAlpha(1f);
                                landed.setScaleX(1f);
                                landed.setScaleY(1f);
                                landed.setVisibility(View.VISIBLE);
                            } else {
                                adapter.notifyDataSetChanged();
                            }
                        }
                        home.removeView(floating);
                    })
                    .start();
            return;
        }

        if (dragView != null) {
            dragView.animate().cancel();
            home.removeView(dragView);
            dragView = null;
        }
        if (hiddenPosition != AdapterView.INVALID_POSITION) {
            hiddenPosition = AdapterView.INVALID_POSITION;
            adapter.notifyDataSetChanged();
        }
    }

    private void reload() {
        pendingLongPressPosition = AdapterView.INVALID_POSITION;
        dismissAppMenu(false);
        finishDrag(false, false);

        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(main, 0);
        List<AppEntry> loaded = new ArrayList<>();
        for (ResolveInfo info : found) {
            if (!info.activityInfo.packageName.equals(getPackageName())) loaded.add(new AppEntry(info, pm));
        }
        Collator collator = Collator.getInstance();
        Collections.sort(loaded, (a, b) -> collator.compare(a.label, b.label));

        apps.clear();
        String saved = getPreferences(MODE_PRIVATE).getString(APP_ORDER, null);
        if (TextUtils.isEmpty(saved)) {
            apps.addAll(loaded);
        } else {
            Map<String, AppEntry> byKey = new HashMap<>();
            for (AppEntry entry : loaded) {
                byKey.put(componentKey(entry), entry);
            }
            for (String key : saved.split("\n")) {
                AppEntry entry = byKey.remove(key);
                if (entry != null) apps.add(entry);
            }
            for (AppEntry entry : loaded) {
                if (byKey.containsKey(componentKey(entry))) {
                    apps.add(entry);
                }
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void saveOrder() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < apps.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(componentKey(apps.get(i)));
        }
        getPreferences(MODE_PRIVATE).edit().putString(APP_ORDER, sb.toString()).apply();
    }

    private static String componentKey(AppEntry entry) {
        return entry.info.activityInfo.packageName + "/" + entry.info.activityInfo.name;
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
        dismissAppMenu(true);
    }

    @Override protected void onDestroy() {
        dismissAppMenu(false);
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

    private LinearLayout createAppCell() {
        LinearLayout cell = new LinearLayout(MainActivity.this);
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
        return cell;
    }

    private static void bindAppCell(LinearLayout cell, AppEntry entry) {
        ((ImageView) cell.getChildAt(0)).setImageDrawable(entry.icon);
        ((TextView) cell.getChildAt(1)).setText(entry.label);
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int position) { return apps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            LinearLayout cell = convert == null ? createAppCell() : (LinearLayout) convert;
            cell.animate().cancel();
            cell.setTranslationX(0f);
            cell.setTranslationY(0f);
            boolean anchored = menuOverlay != null && position == menuAnchorPosition;
            if (anchored) menuAnchor = cell;
            cell.setScaleX(anchored ? 1.08f : 1f);
            cell.setScaleY(anchored ? 1.08f : 1f);
            AppEntry entry = apps.get(position);
            cell.setTag(entry);
            bindAppCell(cell, entry);
            cell.setVisibility(position == hiddenPosition ? View.INVISIBLE : View.VISIBLE);
            return cell;
        }
    }
}
