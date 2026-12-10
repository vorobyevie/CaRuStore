package ru.lixiang.catalog;

import static org.junit.Assert.*;
import java.io.File;
import java.io.IOException;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SplitArchiveTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private List<String> select(String... names) throws IOException {
        File file = temp.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(1);
                zip.closeEntry();
            }
        }
        try (ZipFile zip = new ZipFile(file)) {
            return SplitArchive.select(zip, new String[]{"arm64-v8a", "armeabi-v7a"}, 160)
                    .stream().map(ZipEntry::getName).collect(Collectors.toList());
        }
    }

    @Test public void selectsBasePreferredAbiDisplayDensityAndLanguages() throws IOException {
        assertEquals(Arrays.asList("base.apk", "config.ru.apk", "config.arm64_v8a.apk", "config.mdpi.apk"),
                select("config.ru.apk", "config.armeabi_v7a.apk", "base.apk", "config.arm64_v8a.apk",
                        "config.hdpi.apk", "config.mdpi.apk", "config.ldpi.apk"));
    }

    @Test public void rejectsUnsupportedArchiveLayoutsAndArchitectures() {
        assertThrows(IOException.class, () -> select("config.ru.apk"));
        assertThrows(IOException.class, () -> select("base.apk", "config.x86.apk"));
        assertThrows(IOException.class, () -> select("base.apk", "../config.ru.apk"));
        assertThrows(IOException.class, () -> select("base.apk", "other_feature.apk"));
    }

    @Test public void groupsApksAndApkVersionsByTheSameAppName() {
        CatalogEntry archive = new CatalogEntry("ChatGPT-1.2026.335.apks", "a", 100);
        CatalogEntry older = new CatalogEntry("ChatGPT-1.2026.300.apk", "b", 50);
        assertEquals("ChatGPT", archive.title);
        assertEquals("1.2026.335", archive.version);
        assertEquals(Arrays.asList(archive), CatalogEntry.latest(Arrays.asList(older, archive)));
        assertTrue(CatalogEntry.accepts("ChatGPT.APKS"));
        assertFalse(CatalogEntry.accepts(".apks"));
    }
}
