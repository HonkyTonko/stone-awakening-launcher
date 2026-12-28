package com.stoneawakening.launcher.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionComparatorTest {

    @Test
    void comparesNumericSegmentsNumerically() {
        assertTrue(VersionComparator.compare("1.0.10", "1.0.2") > 0);
        assertTrue(VersionComparator.compare("1.0.2", "1.0.10") < 0);
        assertEquals(0, VersionComparator.compare("1.0.0", "1.0.0"));
        assertEquals(0, VersionComparator.compare("1.0", "1.0.0"));
        assertEquals(0, VersionComparator.compare("v1.2.3", "1.2.3"));
        assertEquals(0, VersionComparator.compare(" V2.0.0 ", "2.0.0"));
    }

    @Test
    void releaseIsNewerThanPreRelease() {
        assertTrue(VersionComparator.compare("1.2.0", "1.2.0-beta.1") > 0);
        assertTrue(VersionComparator.compare("1.2.0-beta.2", "1.2.0-beta.1") > 0);
        assertTrue(VersionComparator.compare("1.2.0-rc1", "1.2.0-beta.9") > 0);
        assertTrue(VersionComparator.compare("1.2.0-beta", "1.2.0") < 0);
    }

    @Test
    void isNewerAcceptsRemoteVersionOnlyWhenGreater() {
        assertTrue(VersionComparator.isNewer("1.0.0", "1.0.1"));
        assertTrue(VersionComparator.isNewer("1.0.9", "1.0.10"));
        assertTrue(VersionComparator.isNewer("1.2.0-beta.1", "1.2.0"));
        assertTrue(VersionComparator.isNewer("1.0.0", "v2.0"));
        assertFalse(VersionComparator.isNewer("1.0.0", "1.0.0"));
        assertFalse(VersionComparator.isNewer("1.1.0", "1.0.9"));
        assertFalse(VersionComparator.isNewer("2.0.0", null));
    }

    @Test
    void handlesNullAndGarbageInputsWithoutThrowing() {
        assertTrue(VersionComparator.compare(null, "1.0.0") < 0);
        assertTrue(VersionComparator.compare("1.0.0", null) > 0);
        assertEquals(0, VersionComparator.compare(null, null));
        assertEquals(0, VersionComparator.compare("", ""));
        // слишком большое число не роняет парсер
        assertTrue(VersionComparator.compare("1.99999999999999999999999999", "1.0") > 0);
    }
}
