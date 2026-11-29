package moye.wear.wraive.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun comparesVersionSegmentsNumerically() {
        assertTrue(UpdateChecker.isNewer("1.10.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewer("2.0", "1.99.99"))
        assertTrue(UpdateChecker.isNewer("1.1.1", "1.1"))
        assertFalse(UpdateChecker.isNewer("1.1.0", "1.1"))
        assertFalse(UpdateChecker.isNewer("1.0.0", "1.0.0"))
    }

    @Test
    fun ignoresPrereleaseSuffix() {
        assertFalse(UpdateChecker.isNewer("1.1.0-beta.2", "1.1.0"))
        assertTrue(UpdateChecker.isNewer("1.2.0-beta.1", "1.1.9"))
    }

    @Test
    fun onlyOffersSourcesCarryingTheNewestVersion() {
        val github = UpdateRelease(
            source = UpdateSource.GITHUB,
            version = "1.2.0",
            notes = "",
            pageUrl = "https://example.com/github",
            apkUrl = "https://example.com/app.apk"
        )
        val gitee = github.copy(source = UpdateSource.GITEE, version = "1.1.0")
        val info = UpdateInfo(
            version = "1.2.0",
            notes = "",
            releases = mapOf(UpdateSource.GITHUB to github, UpdateSource.GITEE to gitee)
        )

        assertEquals(github, info.releaseFor(UpdateSource.GITHUB))
        assertNull(info.releaseFor(UpdateSource.GITEE))
    }
}
