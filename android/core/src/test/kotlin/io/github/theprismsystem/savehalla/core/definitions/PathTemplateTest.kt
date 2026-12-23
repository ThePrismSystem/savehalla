package io.github.theprismsystem.savehalla.core.definitions

import kotlin.test.Test
import kotlin.test.assertEquals

class PathTemplateTest {
    @Test
    fun resolvesAndroidData() {
        assertEquals(
            "/storage/emulated/0/Android/data/org.dolphinemu.dolphinemu/files",
            PathTemplate.resolve("{android_data}/files", "org.dolphinemu.dolphinemu"),
        )
    }

    @Test
    fun resolvesAppDataAndShared() {
        assertEquals("/data/data/pkg/files/x", PathTemplate.resolve("{app_data}/files/x", "pkg"))
        assertEquals("/mnt/sd/PSP", PathTemplate.resolve("{shared}/PSP", "pkg", shared = "/mnt/sd"))
    }

    @Test
    fun resolvesPackage() {
        val resolved = PathTemplate.resolve("{app_data}/shared_prefs/{package}_preferences.xml", "pkg")
        assertEquals("/data/data/pkg/shared_prefs/pkg_preferences.xml", resolved)
    }
}
