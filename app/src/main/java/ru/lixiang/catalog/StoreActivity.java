package ru.lixiang.catalog;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.File;
import java.util.Locale;

public final class StoreActivity extends Activity {
    private static final int SETTINGS = 30, INSTALL = 31, EXPORT = 32, CONFIRM_SPLITS = 33, MATCH = -1, WRAP = -2;
    private static final Locale RU = new Locale("ru");
    private StoreModel model;
    private LinearLayout cards;
    private TextView status;
    private Button refresh, downloading, save;
    private final Runnable observer = this::render;
    private String saveBlob, pendingPackage;
    private boolean resumed;
    private String progressBlob, pendingBlob, installMessage = "";
    private int bg, card, ink, muted, accent, onAccent, tint;
    private float scale;
    private boolean narrow;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        bg = color(night ? "#121A17" : "#F1F4F1");
        card = color(night ? "#202B26" : "#FFFFFF");
        ink = color(night ? "#EDF5EF" : "#172C23");
        muted = color(night ? "#B3C5BA" : "#4D6357");
        accent = color(night ? "#9ADCB2" : "#17634E");
        onAccent = color(night ? "#10291F" : "#FFFFFF");
        tint = color(night ? "#304239" : "#DFEDE3");
        int widthDp = getResources().getConfiguration().screenWidthDp;
        scale = Math.max(1f, Math.min(1.7f, widthDp / 930f));
        narrow = widthDp / scale < 580;
        model = StoreModel.get(this);
        if (saved != null) {
            pendingBlob = saved.getString("pending");
            pendingPackage = saved.getString("splitPackage");
            saveBlob = saved.getString("saveBlob");
            installMessage = saved.getString("notice", "");
        }
        SafeFrame root = new SafeFrame();
        root.setBackgroundColor(bg);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll);
        LinearLayout page = column();
        int margin = dp(narrow ? 18 : 32);
        page.setPadding(margin, dp(26), margin, dp(30));
        scroll.addView(page);
        LinearLayout header = row();
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.mipmap.ic_launcher);
        header.addView(mark, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout titles = column();
        titles.setPadding(dp(13), 0, dp(6), 0);
        titles.addView(text(getString(R.string.app_name), 25, ink, true));
        titles.addView(text(CatalogRepository.REPO, 13, muted, false));
        header.addView(titles, weighted());
        refresh = button("Обновить", false, v -> {
            installMessage = "";
            model.refresh();
        });
        header.addView(refresh);
        page.addView(header);
        TextView heading = text("Приложения", 33, ink, true);
        page.addView(heading, spaced(dp(38)));
        status = text("", 15, muted, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status, spaced(dp(7)));
        save = button("Сохранить APK", false, v -> saveFile());
        LinearLayout.LayoutParams saveLayout = new LinearLayout.LayoutParams(WRAP, WRAP);
        saveLayout.topMargin = dp(8);
        page.addView(save, saveLayout);
        cards = column();
        page.addView(cards, spaced(dp(10)));
        setContentView(root);
        render();
        if (saved == null || !model.loaded) model.refresh();
    }

    @Override protected void onResume() { super.onResume(); resumed = true; if (model != null) render(); }
    @Override protected void onPause() { resumed = false; super.onPause(); }
    @Override protected void onStart() { super.onStart(); model.observe(observer); render(); }
    @Override protected void onStop() { model.detach(observer); super.onStop(); }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("pending", pendingBlob);
        out.putString("saveBlob", model.failedInstall != null ? model.failedInstall : saveBlob);
        out.putString("splitPackage", pendingPackage);
        out.putString("notice", installMessage);
    }
    private void render() {
        if (resumed && model.confirmation != null) {
            Intent confirm = model.confirmation;
            model.confirmation = null;
            try {
                confirm.setFlags(confirm.getFlags() & ~Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivityForResult(confirm, CONFIRM_SPLITS);
            }
            catch (ActivityNotFoundException | SecurityException e) {
                model.finishInstall(pendingBlob, "Системный диалог установки недоступен.");
                return;
            }
        }
        if (model.active != null && model.active.equals(progressBlob) && downloading != null) {
            downloading.setText("Загрузка · " + model.percent + "%");
            return;
        }
        progressBlob = model.active;
        downloading = null;
        refresh.setEnabled(!model.refreshing && model.active == null);
        refresh.setAlpha(refresh.isEnabled() ? 1f : .55f);
        String notice = !installMessage.isEmpty() ? installMessage : model.message;
        if (model.refreshing) notice = "Проверяем репозиторий…";
        if (notice.isEmpty() && model.loaded && model.entries.isEmpty())
            notice = "В папке downloads пока нет APK.";
        status.setText(notice);
        status.setVisibility(notice.isEmpty() ? View.GONE : View.VISIBLE);
        CatalogEntry export = saveEntry();
        save.setVisibility(export != null ? View.VISIBLE : View.GONE);
        if (export != null) save.setText(getString(R.string.save_package, export.format()));
        save.setEnabled(model.active == null && !model.refreshing);
        cards.removeAllViews();
        for (CatalogEntry entry : model.entries) addCard(entry);
    }

    private void addCard(CatalogEntry entry) {
        LinearLayout box = narrow ? column() : row();
        box.setPadding(dp(20), dp(20), dp(20), dp(20));
        box.setBackground(shape(card, 18));
        LinearLayout info = row();
        String name = entry.displayName();
        TextView icon = text(name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(RU), 26, accent, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(shape(tint, 14));
        info.addView(icon, new LinearLayout.LayoutParams(dp(58), dp(58)));
        LinearLayout labels = column();
        labels.setPadding(dp(15), 0, dp(12), 0);
        labels.addView(text(name, 22, ink, true));
        PackageInfo archive = model.archives.get(entry.blob);
        String version = archive != null && archive.versionName != null ? archive.versionName : entry.version;
        String size = String.format(RU, "%.1f МБ", entry.bytes / 1_000_000d);
        labels.addView(text(version.isEmpty() ? size : "Версия " + version + "   ·   " + size, 15, muted, false));
        info.addView(labels, weighted());
        box.addView(info, narrow ? new LinearLayout.LayoutParams(MATCH, WRAP) : weighted());
        LinearLayout actions = row();
        if (narrow) actions.setPadding(0, dp(16), 0, 0);
        boolean idle = model.active == null && !model.refreshing;
        if (archive == null) {
            boolean active = entry.blob.equals(model.active);
            Button get = button(active ? "Загрузка · " + model.percent + "%" : "Скачать", true, v -> {
                installMessage = ""; model.download(entry);
            });
            actions.addView(get);
            get.setEnabled(idle);
            if (active) downloading = get;
        } else {
            PackageInfo installed = installed(archive.packageName);
            long current = installed == null ? -1 : installed.getLongVersionCode();
            long available = archive.getLongVersionCode();
            if (installed != null) {
                String label = current > available ? "Установлена более новая версия" :
                        current == available ? "Установлено" : "Установлена версия " + installed.versionName;
                labels.addView(text(label, 14, accent, false));
            }
            if (current >= available) {
                Intent launch = getPackageManager().getLaunchIntentForPackage(archive.packageName);
                if (launch != null) actions.addView(button("Открыть", true, v -> {
                    try { startActivity(launch); } catch (ActivityNotFoundException ex) { tell("Приложение недоступно."); }
                }));
            }
            if (current <= available) {
                String verb = installed == null ? "Установить" : current < available ? "Обновить" : "Переустановить";
                Button install = button(verb, current != available, v -> requestInstall(entry));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
                if (actions.getChildCount() != 0) lp.leftMargin = dp(8);
                actions.addView(install, lp);
                install.setEnabled(idle);
            }
        }
        box.addView(actions);
        cards.addView(box, spaced(dp(12)));
    }

    private PackageInfo installed(String name) {
        try { return getPackageManager().getPackageInfo(name, 0); }
        catch (PackageManager.NameNotFoundException e) { return null; }
    }

    private void requestInstall(CatalogEntry entry) {
        saveBlob = null;
        model.failedInstall = null;
        installMessage = "";
        pendingBlob = entry.blob;
        pendingPackage = entry.split() ? model.archives.get(entry.blob).packageName : null;
        if (getPackageManager().canRequestPackageInstalls()) { launchInstaller(); return; }
        Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName()));
        if (settings.resolveActivity(getPackageManager()) == null) { launchInstaller(); return; }
        try {
            startActivityForResult(settings, SETTINGS);
        } catch (ActivityNotFoundException | SecurityException e) {
            launchInstaller(); // On OEM builds the installer can provide the permission prompt itself.
        }
    }

    private void launchInstaller() {
        if (pendingBlob == null || !pendingBlob.matches("[a-f0-9]{40}")) return;
        File apk = new File(new File(getCacheDir(), "packages"), pendingBlob + (pendingPackage == null ? ".apk" : ".apks"));
        if (!apk.isFile()) { pendingBlob = null; tell("Файл удалён из кэша. Скачайте его ещё раз."); model.refresh(); return; }
        if (pendingPackage != null) {
            model.installSplits(apk, pendingBlob, pendingPackage);
            return;
        }
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".packages", apk);
        Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true);
        try {
            startActivityForResult(install, INSTALL);
        } catch (ActivityNotFoundException | SecurityException e) {
            saveBlob = pendingBlob; pendingBlob = null;
            tell("Системный установщик недоступен на этой прошивке.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SETTINGS && pendingBlob != null) {
            if (getPackageManager().canRequestPackageInstalls()) launchInstaller();
            else { saveBlob = pendingBlob; pendingBlob = null; tell(getString(R.string.allow_catalog_installs, getString(R.string.app_name))); }
        } else if (request == INSTALL && pendingBlob != null) {
            saveBlob = result == RESULT_OK ? null : pendingBlob;
            pendingBlob = null;
            if (result == RESULT_OK) tell("Приложение установлено.");
            else if (!getPackageManager().canRequestPackageInstalls())
                tell("Система не разрешила каталогу устанавливать приложения.");
            else tell("Установка не завершена.");
        } else if (request == CONFIRM_SPLITS) {
            model.confirmationClosed(result == RESULT_OK);
        } else if (request == EXPORT && result == RESULT_OK && data != null && data.getData() != null) {
            CatalogEntry entry = saveEntry();
            if (entry != null) { installMessage = ""; model.export(entry, data.getData()); }
        }
    }

    private CatalogEntry saveEntry() {
        String blob = model.failedInstall != null ? model.failedInstall : saveBlob;
        for (CatalogEntry entry : model.entries) if (entry.blob.equals(blob) && model.archives.containsKey(entry.blob)) return entry;
        return null;
    }

    private void saveFile() {
        CatalogEntry entry = saveEntry();
        if (entry == null) return;
        installMessage = "";
        if (Build.VERSION.SDK_INT >= 29) {
            model.export(entry, null);
        } else {
            Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(entry.mimeType()).putExtra(Intent.EXTRA_TITLE, entry.filename);
            try { startActivityForResult(create, EXPORT); }
            catch (ActivityNotFoundException e) { tell("Системный выбор файла недоступен."); }
        }
    }

    private void tell(String message) { installMessage = message; render(); }
    private int dp(float n) { return Math.round(n * scale * getResources().getDisplayMetrics().density); }
    private int color(String s) { return Color.parseColor(s); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private LinearLayout.LayoutParams weighted() { return new LinearLayout.LayoutParams(0, WRAP, 1f); }
    private LinearLayout.LayoutParams spaced(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, WRAP); p.topMargin = top; return p;
    }
    private TextView text(String value, int sp, int paint, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextColor(paint); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * scale);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private GradientDrawable shape(int fill, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius)); return d;
    }
    private Button button(String title, boolean primary, View.OnClickListener click) {
        Button b = new Button(this);
        b.setAllCaps(false); b.setText(title); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * scale);
        b.setTextColor(primary ? onAccent : accent);
        b.setMinHeight(dp(48)); b.setMinimumHeight(dp(48)); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x337F9C89), shape(primary ? accent : tint, 13), null));
        b.setStateListAnimator(null);
        b.setOnClickListener(click);
        return b;
    }

    // Some Li Auto builds place a vendor quick bar over the activity's actual window.
    private final class SafeFrame extends FrameLayout {
        final Rect visible = new Rect();
        final int[] origin = new int[2];
        SafeFrame() { super(StoreActivity.this); }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            fit(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
            super.onMeasure(widthSpec, heightSpec);
        }
        @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
            fit(getWidth(), getHeight());
            return super.onApplyWindowInsets(insets);
        }
        private void fit(int w, int h) {
            if (!isAttachedToWindow() || w <= 0 || h <= 0) return;
            getWindowVisibleDisplayFrame(visible); getLocationOnScreen(origin);
            int l = Math.max(0, visible.left - origin[0]), t = Math.max(0, visible.top - origin[1]);
            int r = Math.max(0, origin[0] + w - visible.right), b = Math.max(0, origin[1] + h - visible.bottom);
            if (!visible.isEmpty() && l + r < w && t + b < h &&
                    (l != getPaddingLeft() || t != getPaddingTop() || r != getPaddingRight() || b != getPaddingBottom()))
                setPadding(l, t, r, b);
        }
    }
}
