package ru.lixiang.catalog;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class StoreModel {
    final CatalogRepository repo;
    private final Context app;
    Intent confirmation;
    String failedInstall;
    private int confirmingSession = -1;
    private int dismissedSession = -1;
    private String installingBlob;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    List<CatalogEntry> entries = Collections.emptyList();
    Map<String, PackageInfo> archives = new HashMap<>();
    boolean refreshing, loaded;
    String active, message = "";
    int percent;
    private static StoreModel instance;
    private final Set<Runnable> listeners = new HashSet<>();

    static StoreModel get(Context context) {
        if (instance == null) instance = new StoreModel(context);
        return instance;
    }
    void observe(Runnable listener) { listeners.add(listener); }
    void detach(Runnable listener) { listeners.remove(listener); }

    private StoreModel(Context context) { app = context.getApplicationContext(); repo = new CatalogRepository(app); }
    void changed() { for (Runnable listener : new ArrayList<>(listeners)) listener.run(); }

    void refresh() {
        if (refreshing || active != null) return;
        refreshing = true;
        message = "";
        changed();
        worker.execute(() -> {
            List<CatalogEntry> list;
            String warning = "";
            try {
                list = repo.refresh();
            } catch (Exception failure) {
                try {
                    list = repo.cached();
                    warning = "Сохранённый каталог. " + explain(failure);
                } catch (Exception unavailable) {
                    String error = "Не удалось получить каталог. " + explain(failure);
                    main.post(() -> { refreshing = false; message = error; changed(); });
                    return;
                }
            }
            List<CatalogEntry> result = list;
            String notice = warning;
            Map<String, PackageInfo> saved = new HashMap<>();
            for (CatalogEntry entry : result) {
                PackageInfo info = repo.archive(entry);
                if (info != null) saved.put(entry.blob, info);
            }
            main.post(() -> {
                entries = result; archives = saved; refreshing = false; loaded = true;
                message = notice; changed();
            });
        });
    }

    void download(CatalogEntry entry) {
        if (active != null || refreshing) return;
        active = entry.blob; percent = 0; message = ""; changed();
        worker.execute(() -> {
            try {
                PackageInfo info = repo.download(entry, value -> main.post(() -> { percent = value; changed(); }));
                main.post(() -> {
                    archives.put(entry.blob, info); active = null; changed();
                });
            } catch (Exception failure) {
                main.post(() -> { active = null; message = "Ошибка загрузки. " + explain(failure); changed(); });
            }
        });
    }

    void installSplits(File file, String blob, String packageName) {
        if (active != null) return;
        installingBlob = blob; active = "install"; failedInstall = null; message = "Подготовка пакетов…"; changed();
        worker.execute(() -> {
            try {
                SplitInstaller.install(app, file, blob, packageName);
            } catch (Exception failure) {
                main.post(() -> finishInstall(blob, "Не удалось установить приложение. " + explain(failure)));
            }
        });
    }

    void installResult(Intent intent) {
        String blob = intent.getStringExtra("blob");
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        int id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
        if (id >= 0 && id == dismissedSession && status != PackageInstaller.STATUS_SUCCESS) return;
        if (installingBlob != null && !installingBlob.equals(blob)) return;
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            confirmingSession = id;
            installingBlob = blob;
            confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmation != null) {
                active = "install"; message = "Подтвердите установку в системном диалоге."; changed(); return;
            }
        }
        if (status == PackageInstaller.STATUS_SUCCESS) finishInstall(null, "Приложение установлено.");
        else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) finishInstall(blob, "Установка отменена.");
        else if (status == PackageInstaller.STATUS_FAILURE_BLOCKED) finishInstall(blob, "Прошивка заблокировала установку приложения.");
        else {
            String detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            finishInstall(blob, "Установка не завершена." + (detail == null ? "" : " " + detail));
        }
    }

    void confirmationClosed(boolean accepted) {
        final int id = confirmingSession;
        if (id < 0 || accepted || app.getPackageManager().canRequestPackageInstalls()) return;
        // The L7 installer rejects an untrusted source and may omit the final callback.
        main.postDelayed(() -> {
            if (confirmingSession != id || app.getPackageManager().canRequestPackageInstalls()) return;
            dismissedSession = id;
            try { app.getPackageManager().getPackageInstaller().abandonSession(id); }
            catch (SecurityException | IllegalStateException ignored) { /* Already finished. */ }
            finishInstall(installingBlob, "Система не разрешила установку из CaRuStore.");
        }, 2500);
    }

    void finishInstall(String failedBlob, String notice) {
        confirmingSession = -1; installingBlob = null;
        confirmation = null; active = null; failedInstall = failedBlob; message = notice; changed();
    }

    void export(CatalogEntry entry, Uri document) {
        if (active != null || refreshing) return;
        active = "export"; message = "Сохраняем " + entry.format() + "…"; changed();
        worker.execute(() -> {
            String result;
            try {
                repo.export(entry, document);
                result = entry.format() + (document == null ? " сохранён в Загрузки / " + CatalogRepository.EXPORT_DIRECTORY + "." : " сохранён.");
            } catch (Exception failure) {
                result = "Не удалось сохранить файл. " + explain(failure);
            }
            String notice = result;
            main.post(() -> { active = null; message = notice; changed(); });
        });
    }

    private static String explain(Exception failure) {
        if (failure instanceof java.net.UnknownHostException || failure instanceof java.net.ConnectException)
            return "Проверьте подключение к интернету.";
        if (failure instanceof java.net.SocketTimeoutException) return "Сервер не ответил вовремя.";
        return failure.getLocalizedMessage() == null ? "Попробуйте ещё раз." : failure.getLocalizedMessage();
    }
}
