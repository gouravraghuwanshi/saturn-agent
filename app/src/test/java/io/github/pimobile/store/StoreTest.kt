package io.github.pimobile.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreTest {
    @Test
    fun filterQueriesUseCommaKeywords() {
        assertEquals("", Store.Filter.ALL.query)
        assertEquals(",extension", Store.Filter.EXTENSIONS.query)
        assertEquals(",skill", Store.Filter.SKILLS.query)
        assertEquals(",theme", Store.Filter.THEMES.query)
    }

    @Test
    fun pkgHandlesNpmAndNonNpmSources() {
        val npmPkg = Store.Pkg("pi-web-access", "0.48.0", "", 0, emptyList(), "")
        assertTrue(npmPkg.isNpm)
        assertEquals("npm:pi-web-access", npmPkg.installSpec)
        assertEquals("https://pi.dev/packages/pi-web-access", npmPkg.pageUrl)

        val gitPkg = Store.Pkg("https://github.com/user/repo", "", "Installed", 0, emptyList(), "", source = "https://github.com/user/repo")
        assertFalse(gitPkg.isNpm)
        assertEquals("https://github.com/user/repo", gitPkg.installSpec)
        assertEquals("https://github.com/user/repo", gitPkg.pageUrl)
    }
}
