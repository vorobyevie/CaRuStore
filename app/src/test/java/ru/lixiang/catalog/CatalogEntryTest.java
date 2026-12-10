package ru.lixiang.catalog;

import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;
import org.junit.Test;

public class CatalogEntryTest {
    private CatalogEntry file(String name) { return new CatalogEntry(name, "f", 100); }

    @Test public void showsNewApplicationsAndSelectsNewestNumericVersion() {
        List<CatalogEntry> list = CatalogEntry.latest(Arrays.asList(file("Hitmos-L7-0.3.7-debug.apk"),
                file("Radio-1.10.apk"), file("Hitmos-L7-0.3.0-debug.apk"), file("Maps.apk"), file("Radio-1.9.apk")));
        assertEquals(3, list.size());
        assertEquals("Hitmos L7", list.get(0).displayName());
        assertEquals("0.3.7", list.get(0).version);
        assertEquals("Maps", list.get(1).title);
        assertEquals("1.10", list.get(2).version);
    }

    @Test public void prefersReleaseAndPreservesDifferentNamedVariants() {
        List<CatalogEntry> list = CatalogEntry.latest(Arrays.asList(file("Radio-v2.0-debug.apk"),
                file("Radio-2.0-release.apk"), file("Radio-lite-2.0.apk")));
        assertEquals(2, list.size());
        assertEquals("Radio-2.0-release.apk", list.get(0).filename);
    }

    @Test public void gitHashIncludesHeaderAndBytes() {
        assertEquals("e69de29bb2d1d6434b8b29ae775ad8c2e48c5391",
                CatalogRepository.hex(CatalogRepository.gitBlobDigest(0).digest()));
    }
}
