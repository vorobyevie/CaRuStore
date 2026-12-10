package ru.lixiang.catalog;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CatalogEntry {
    private static final Pattern VERSIONED = Pattern.compile(
            "^(.+?)[-_ ]v?(\\d+(?:\\.\\d+)*)(?:[-_](debug|release))?$", Pattern.CASE_INSENSITIVE);
    final String filename, title, version, blob;
    final long bytes;
    private final boolean debug;

    CatalogEntry(String filename, String blob, long bytes) {
        this.filename = filename;
        this.blob = blob;
        this.bytes = bytes;
        String stem = filename.substring(0, filename.lastIndexOf('.'));
        Matcher parts = VERSIONED.matcher(stem);
        boolean matched = parts.matches();
        title = matched ? parts.group(1) : stem;
        version = matched ? parts.group(2) : "";
        debug = matched && "debug".equalsIgnoreCase(parts.group(3));
    }

    static boolean accepts(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return name.lastIndexOf('.') > 0 && (lower.endsWith(".apk") || lower.endsWith(".apks"));
    }

    boolean split() { return filename.toLowerCase(Locale.ROOT).endsWith(".apks"); }
    String format() { return split() ? "APKS" : "APK"; }
    String mimeType() { return split() ? "application/octet-stream" : "application/vnd.android.package-archive"; }

    String displayName() { return title.replace('-', ' ').replace('_', ' '); }

    static List<CatalogEntry> latest(List<CatalogEntry> entries) {
        TreeMap<String, CatalogEntry> byTitle = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (CatalogEntry entry : entries) {
            CatalogEntry previous = byTitle.get(entry.title);
            if (previous == null || compare(entry, previous) > 0) byTitle.put(entry.title, entry);
        }
        List<CatalogEntry> result = new ArrayList<>(byTitle.values());
        result.sort(Comparator.comparing(e -> e.displayName().toLowerCase(Locale.ROOT)));
        return result;
    }

    private static int compare(CatalogEntry a, CatalogEntry b) {
        if (a.version.isEmpty() != b.version.isEmpty()) return a.version.isEmpty() ? -1 : 1;
        String[] x = a.version.split("\\."), y = b.version.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            BigInteger left = i < x.length && !x[i].isEmpty() ? new BigInteger(x[i]) : BigInteger.ZERO;
            BigInteger right = i < y.length && !y[i].isEmpty() ? new BigInteger(y[i]) : BigInteger.ZERO;
            int order = left.compareTo(right);
            if (order != 0) return order;
        }
        if (a.debug != b.debug) return a.debug ? -1 : 1;
        return a.filename.compareTo(b.filename);
    }
}
