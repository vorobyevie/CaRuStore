package ru.lixiang.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Flat APKS format: base.apk and configuration splits, all at the archive root. */
final class SplitArchive {
    private static final long MAX_EXPANDED = 512L * 1024 * 1024;
    private static final List<String> ABIS = Arrays.asList(
            "arm64_v8a", "armeabi_v7a", "armeabi", "x86_64", "x86", "riscv64", "mips64", "mips");
    private static final List<String> DENSITIES = Arrays.asList(
            "ldpi", "mdpi", "tvdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi");
    private static final int[] DPI = {120, 160, 213, 240, 320, 480, 640};

    static List<ZipEntry> select(ZipFile zip, String[] supportedAbis, int dpi) throws IOException {
        Set<String> names = new HashSet<>();
        List<ZipEntry> selected = new ArrayList<>();
        long total = 0;
        int bestAbi = Integer.MAX_VALUE;
        boolean hasAbi = false;
        ZipEntry abi = null, density = null;
        int bestDpi = 0;
        Enumeration<? extends ZipEntry> files = zip.entries();
        while (files.hasMoreElements()) {
            ZipEntry entry = files.nextElement();
            String name = entry.getName();
            long size = entry.getSize();
            if (!names.add(name) || names.size() > 256 || size <= 0 || size > MAX_EXPANDED - total)
                throw new IOException("Повреждённый или слишком большой архив APKS");
            total += size;
            if (name.equals("base.apk")) {
                selected.add(0, entry);
                continue;
            }
            if (!name.matches("config\\.[a-zA-Z0-9_+-]+\\.apk"))
                throw new IOException("Ожидается архив с base.apk и config.*.apk в корне");
            String qualifier = name.substring(7, name.length() - 4);
            if (ABIS.contains(qualifier)) {
                hasAbi = true;
                for (int i = 0; i < supportedAbis.length && i < bestAbi; i++) {
                    if (qualifier.equals(supportedAbis[i].replace('-', '_'))) {
                        abi = entry;
                        bestAbi = i;
                        break;
                    }
                }
            } else if (DENSITIES.contains(qualifier)) {
                int candidate = DPI[DENSITIES.indexOf(qualifier)];
                if (density == null || Math.abs(candidate - dpi) < Math.abs(bestDpi - dpi)
                        || (Math.abs(candidate - dpi) == Math.abs(bestDpi - dpi) && candidate > bestDpi)) {
                    density = entry;
                    bestDpi = candidate;
                }
            } else if (qualifier.matches("[a-z]{2,3}([_-]r?[A-Za-z0-9]{2,8})*|b\\+[A-Za-z0-9+]+")) {
                selected.add(entry); // Keep the included translations when the driver changes language.
            } else {
                throw new IOException("Неподдерживаемая конфигурация APKS: " + qualifier);
            }
        }
        if (!names.contains("base.apk")) throw new IOException("В архиве отсутствует base.apk");
        if (hasAbi && abi == null) throw new IOException("В архиве нет APK для процессора устройства");
        if (abi != null) selected.add(abi);
        if (density != null) selected.add(density);
        return selected;
    }

    static void copy(ZipFile zip, ZipEntry part, OutputStream output) throws IOException {
        long count = 0;
        try (InputStream input = zip.getInputStream(part)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = input.read(buffer)) != -1;) {
                count += n;
                if (count > part.getSize()) throw new IOException("Неверный размер APK в архиве");
                output.write(buffer, 0, n);
            }
        }
        if (count != part.getSize()) throw new IOException("Неполный APK в архиве");
    }
}
