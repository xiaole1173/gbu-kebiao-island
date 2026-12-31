package com.gbu.classisland.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCacheTest {
    @Test fun matchesOnlySamePackageAndVersion() {
        assertTrue(matchesCachedApk("com.gbu.classisland", 14, "com.gbu.classisland", 14L))
        assertFalse(matchesCachedApk("com.gbu.classisland", 15, "com.gbu.classisland", 14L))
        assertFalse(matchesCachedApk("com.gbu.classisland", 14, "com.gbu.classisland", null))
        assertFalse(matchesCachedApk("com.gbu.classisland", 14, null, 14L))
        assertFalse(matchesCachedApk("com.gbu.classisland", 14, "com.other.app", 14L))
    }
}
