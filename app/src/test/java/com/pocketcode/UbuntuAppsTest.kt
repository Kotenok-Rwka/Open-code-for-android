package com.pocketcode

import com.pocketcode.ui.UbuntuApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UbuntuAppsTest {
    @Test
    fun idsAreUniqueAndCategoriesKnown() {
        assertEquals(UbuntuApps.ALL.size, UbuntuApps.ALL.map { it.id }.toSet().size)
        for (a in UbuntuApps.ALL) assertTrue(a.id, a.category in UbuntuApps.CATEGORIES)
        for (c in UbuntuApps.CATEGORIES) assertTrue(c, UbuntuApps.byCategory(c).isNotEmpty())
    }

    @Test
    fun everyAppHasPackagesAndDescription() {
        for (a in UbuntuApps.ALL) {
            assertTrue(a.id, a.packages.isNotEmpty())
            assertTrue(a.id, a.packages.all { it.matches(Regex("[a-z0-9][a-z0-9+.-]*")) })
            assertTrue(a.id, a.about.length > 10)
        }
    }

    @Test
    fun installUsesAptWithoutRecommendsAndUpdatesFirst() {
        val cmd = UbuntuApps.installCommand(UbuntuApps.find("python")!!)
        assertTrue(cmd.contains("apt-get"))
        assertTrue(cmd.indexOf(" update") < cmd.indexOf("install -y"))
        assertTrue(cmd.contains("--no-install-recommends"))
        assertTrue(cmd.contains("python3-pip"))
        assertFalse(cmd.contains("apk "))
    }

    @Test
    fun installAddsVersionCheckWhenKnown() {
        assertTrue(UbuntuApps.installCommand(UbuntuApps.find("git")!!).contains("git --version"))
        assertNotNull(UbuntuApps.find("nano"))
    }

    @Test
    fun readyOnlyForInstalledUbuntu() {
        assertTrue(UbuntuApps.ready(true, "UBUNTU"))
        assertFalse(UbuntuApps.ready(true, "ALPINE"))
        assertFalse(UbuntuApps.ready(false, "UBUNTU"))
    }
}
