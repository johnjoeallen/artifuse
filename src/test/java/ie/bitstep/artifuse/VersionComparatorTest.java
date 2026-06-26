package ie.bitstep.artifuse;

import ie.bitstep.artifuse.model.VersionComparator;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VersionComparatorTest {

    private final VersionComparator comparator = VersionComparator.INSTANCE;

    @Test
    void sortsSimpleVersionsNumerically() {
        List<String> versions = Arrays.asList("1.9.0", "1.10.0", "1.2.0", "1.1.0");
        versions.sort(comparator);

        assertEquals(List.of("1.1.0", "1.2.0", "1.9.0", "1.10.0"), versions);
    }

    @Test
    void snapshotSortsAfterBaseVersion() {
        List<String> versions = Arrays.asList("1.0.0-SNAPSHOT", "1.0.0", "2.0.0-SNAPSHOT", "2.0.0");
        versions.sort(comparator);

        // 1.0.0 < 1.0.0-SNAPSHOT < 2.0.0 < 2.0.0-SNAPSHOT
        int idx100 = versions.indexOf("1.0.0");
        int idxSnap100 = versions.indexOf("1.0.0-SNAPSHOT");
        int idx200 = versions.indexOf("2.0.0");
        int idxSnap200 = versions.indexOf("2.0.0-SNAPSHOT");

        assertTrue(idx100 < idxSnap100, "1.0.0 should come before 1.0.0-SNAPSHOT");
        assertTrue(idxSnap100 < idx200, "1.0.0-SNAPSHOT should come before 2.0.0");
        assertTrue(idx200 < idxSnap200, "2.0.0 should come before 2.0.0-SNAPSHOT");
    }

    @Test
    void isReleaseReturnsTrueForStableVersions() {
        assertTrue(comparator.isRelease("1.0.0"));
        assertTrue(comparator.isRelease("2.3.4"));
        assertTrue(comparator.isRelease("1.0.0.Final"));
    }

    @Test
    void isReleaseReturnsFalseForSnapshots() {
        assertFalse(comparator.isRelease("1.0.0-SNAPSHOT"));
        assertFalse(comparator.isRelease("2.0.0-SNAPSHOT"));
    }

    @Test
    void comparesEqualVersions() {
        assertEquals(0, comparator.compare("1.0.0", "1.0.0"));
        assertEquals(0, comparator.compare("2.3.4", "2.3.4"));
    }

    @Test
    void handlesNullValues() {
        assertTrue(comparator.compare(null, "1.0.0") < 0);
        assertTrue(comparator.compare("1.0.0", null) > 0);
        assertEquals(0, comparator.compare(null, null));
    }

    @Test
    void sortsThreePartVersions() {
        List<String> versions = Arrays.asList("3.0.0", "1.0.0", "2.0.0");
        versions.sort(comparator);

        assertEquals(List.of("1.0.0", "2.0.0", "3.0.0"), versions);
    }

    @Test
    void numericBeforeLexicographic() {
        // 9 < 10 numerically; if lexicographic, "10" < "9"
        assertTrue(comparator.compare("1.9", "1.10") < 0);
        assertTrue(comparator.compare("1.10", "1.9") > 0);
    }
}
