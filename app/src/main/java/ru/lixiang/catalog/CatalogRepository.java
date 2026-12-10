package ru.lixiang.catalog;

import android.content.Context;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.ZipFile;

final class CatalogRepository {
    static final String EXPORT_DIRECTORY = "CaRuStore";
    static final String REPO = "vorobyevie/CaRuStore";
    private static final String INDEX = "https://api.github.com/repos/" + REPO + "/contents/downloads";
    private static final long MAX_APK = 100L * 1024 * 1024;
    private final Context app;
    private final AtomicFile index;
    private final File packages;

    CatalogRepository(Context context) {
        app = context.getApplicationContext();
        index = new AtomicFile(new File(app.getFilesDir(), "carustore-catalog.json"));
        packages = new File(app.getCacheDir(), "packages");
    }

    List<CatalogEntry> cached() throws IOException, JSONException {
        return parse(new String(index.readFully(), StandardCharsets.UTF_8));
    }

    List<CatalogEntry> refresh() throws IOException, JSONException {
        HttpURLConnection conn = open(INDEX);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            checkResponse(conn);
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (InputStream input = conn.getInputStream()) {
                byte[] buffer = new byte[16384];
                for (int n; (n = input.read(buffer)) != -1;) {
                    if (data.size() + n > 4 * 1024 * 1024) throw new IOException("Слишком большой список файлов");
                    data.write(buffer, 0, n);
                }
            }
            byte[] raw = data.toByteArray();
            List<CatalogEntry> entries = parse(new String(raw, StandardCharsets.UTF_8));
            FileOutputStream file = index.startWrite();
            try {
                file.write(raw);
                index.finishWrite(file);
            } catch (IOException e) {
                index.failWrite(file);
                throw e;
            }
            return entries;
        } finally { conn.disconnect(); }
    }

    private static List<CatalogEntry> parse(String json) throws JSONException, IOException {
        JSONArray array = new JSONArray(json);
        if (array.length() >= 1000) throw new IOException("GitHub ограничил список файлов в папке downloads");
        List<CatalogEntry> entries = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            String name = item.optString("name");
            if (!"file".equals(item.optString("type")) || !CatalogEntry.accepts(name)) continue;
            String sha = item.getString("sha");
            long bytes = item.getLong("size");
            if (name.length() <= 4 || name.contains("/") || !("downloads/" + name).equals(item.optString("path"))
                    || !sha.matches("[0-9a-f]{40}") || bytes <= 0 || bytes > MAX_APK) continue;
            entries.add(new CatalogEntry(name, sha, bytes));
        }
        return CatalogEntry.latest(entries);
    }

    File file(CatalogEntry e) { return new File(packages, e.blob + (e.split() ? ".apks" : ".apk")); }

    PackageInfo archive(CatalogEntry e) {
        File apk = file(e);
        if (!apk.isFile() || apk.length() != e.bytes) return null;
        try { return readArchive(e, apk); }
        catch (IOException invalid) { return null; }
    }

    private PackageInfo readArchive(CatalogEntry entry, File file) throws IOException {
        if (!entry.split()) return app.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(), 0);
        try (ZipFile zip = new ZipFile(file)) {
            java.util.zip.ZipEntry base = SplitInstaller.parts(app, zip).get(0);
            File tmp = File.createTempFile("inspect-", ".apk", packages);
            try {
                try (OutputStream out = new FileOutputStream(tmp)) { SplitArchive.copy(zip, base, out); }
                return app.getPackageManager().getPackageArchiveInfo(tmp.getAbsolutePath(), 0);
            } finally { tmp.delete(); }
        }
    }

    void export(CatalogEntry entry, Uri document) throws IOException {
        ContentResolver resolver = app.getContentResolver();
        Uri dest = document;
        if (dest == null) {
            if (Build.VERSION.SDK_INT < 29) throw new IOException("Выберите место сохранения");
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, entry.filename);
            values.put(MediaStore.MediaColumns.MIME_TYPE, entry.mimeType());
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + EXPORT_DIRECTORY);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            dest = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (dest == null) throw new IOException("Папка загрузок недоступна");
        }
        try {
            try (InputStream input = new FileInputStream(file(entry)); OutputStream output = resolver.openOutputStream(dest)) {
                if (output == null) throw new IOException("Не удалось открыть файл");
                byte[] buffer = new byte[65536];
                for (int n; (n = input.read(buffer)) != -1;) output.write(buffer, 0, n);
            }
            if (document == null && Build.VERSION.SDK_INT >= 29) {
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (resolver.update(dest, ready, null, null) != 1) throw new IOException("Не удалось завершить сохранение");
            }
        } catch (IOException | RuntimeException e) {
            if (document == null) resolver.delete(dest, null, null);
            throw e;
        }
    }

    interface Progress { void percent(int value); }

    PackageInfo download(CatalogEntry e, Progress progress) throws IOException {
        if (!packages.isDirectory() && !packages.mkdirs()) throw new IOException("Нет места для загрузки");
        File tmp = File.createTempFile("download-", ".apk", packages);
        String url = "https://raw.githubusercontent.com/" + REPO + "/HEAD/downloads/" + Uri.encode(e.filename);
        HttpURLConnection conn = open(url);
        try {
            checkResponse(conn);
            MessageDigest digest = gitBlobDigest(e.bytes);
            long count = 0;
            int last = -1;
            try (InputStream in = conn.getInputStream(); OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) != -1;) {
                    count += n;
                    if (count > e.bytes) throw changed();
                    digest.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                    int percent = (int) (count * 100 / e.bytes);
                    if (percent != last) { last = percent; progress.percent(percent); }
                }
            }
            if (count != e.bytes || !hex(digest.digest()).equals(e.blob)) throw changed();
            PackageInfo info = readArchive(e, tmp);
            if (info == null)
                throw new IOException("Android не распознал файл как APK");
            if (!tmp.renameTo(file(e))) throw new IOException("Не удалось сохранить пакет");
            return info;
        } finally {
            conn.disconnect();
            if (tmp.exists()) tmp.delete();
        }
    }

    static MessageDigest gitBlobDigest(long bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            digest.update(("blob " + bytes + (char) 0).getBytes(StandardCharsets.US_ASCII));
            return digest;
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) text.append(Character.forDigit((b & 255) >>> 4, 16)).append(Character.forDigit(b & 15, 16));
        return text.toString();
    }

    private static IOException changed() {
        return new IOException("Файл отличается от записи GitHub. Обновите каталог и повторите загрузку");
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "CaRuStore");
        return conn;
    }

    private static void checkResponse(HttpURLConnection c) throws IOException {
        int status = c.getResponseCode();
        if (status == 403 || status == 429) throw new IOException("GitHub временно ограничил доступ. Повторите позже");
        if (status != 200) throw new IOException("GitHub вернул HTTP " + status);
    }
}
