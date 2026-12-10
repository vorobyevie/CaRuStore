package ru.lixiang.catalog;

import android.content.Context;
import android.net.Uri;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class StoreModel {
    final CatalogRepository repo;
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

    private StoreModel(Context context) { repo = new CatalogRepository(context); }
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
                repo.download(entry, value -> main.post(() -> { percent = value; changed(); }));
                PackageInfo info = repo.archive(entry);
                if (info == null) throw new IOException("Повторите загрузку APK");
                main.post(() -> {
                    archives.put(entry.blob, info); active = null; changed();
                });
            } catch (Exception failure) {
                main.post(() -> { active = null; message = "Ошибка загрузки. " + explain(failure); changed(); });
            }
        });
    }

    void installOnEmulator(Context context, CatalogEntry entry) {
        if (active != null || refreshing) return;
        active = "emulator-install";
        message = "Устанавливаем через подключённый Mac…";
        changed();
        worker.execute(() -> {
            String result;
            try {
                EmulatorInstaller.install(context, entry, repo.file(entry));
                result = entry.displayName() + " установлен.";
            } catch (IOException failure) {
                result = "Установка не подтверждена. " + explain(failure);
            }
            String notice = result;
            main.post(() -> { active = null; message = notice; changed(); });
        });
    }

    void export(CatalogEntry entry, Uri document) {
        if (active != null || refreshing) return;
        active = "export"; message = "Сохраняем APK…"; changed();
        worker.execute(() -> {
            String result;
            try {
                repo.export(entry, document);
                result = document == null ? "APK сохранён в Загрузки / " + CatalogRepository.EXPORT_DIRECTORY + "." : "APK сохранён.";
            } catch (Exception failure) {
                result = "Не удалось сохранить APK. " + explain(failure);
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
