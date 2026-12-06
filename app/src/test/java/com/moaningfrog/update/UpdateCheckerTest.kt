package com.moaningfrog.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private val release = """
        {"tag_name":"v1.5","html_url":"https://github.com/slightgrey/Moaning-Frog/releases/tag/v1.5",
         "draft":false,"prerelease":false,
         "assets":[
           {"name":"MoaningFrog-1.5.apk","size":100,"digest":"sha256:ABCDEF",
            "browser_download_url":"https://github.com/slightgrey/Moaning-Frog/releases/download/v1.5/MoaningFrog-1.5.apk"},
           {"name":"MoaningFrog-1.5.msi","size":200,"digest":null,
            "browser_download_url":"https://github.com/slightgrey/Moaning-Frog/releases/download/v1.5/MoaningFrog-1.5.msi"}
         ]}
    """.trimIndent()

    @Test fun picksTheRightFileForEachPlatform() {
        val apk = UpdateChecker.parseLatest(release, ".apk")!!
        assertEquals("1.5", apk.version)
        assertEquals("MoaningFrog-1.5.apk", apk.assetName)
        assertEquals(100L, apk.assetSize)
        assertEquals("abcdef", apk.sha256)
        val msi = UpdateChecker.parseLatest(release, ".msi")!!
        assertEquals("MoaningFrog-1.5.msi", msi.assetName)
        assertNull(msi.sha256)
    }

    @Test fun ignoresFilesHostedOutsideThisRepo() {
        val evil = release.replace("https://github.com/slightgrey/Moaning-Frog/releases/download/v1.5/MoaningFrog-1.5.apk", "https://example.com/x.apk")
        assertNull(UpdateChecker.parseLatest(evil, ".apk"))
    }

    @Test fun ignoresDraftsAndPrereleases() {
        assertNull(UpdateChecker.parseLatest(release.replace("\"prerelease\":false", "\"prerelease\":true"), ".apk"))
        assertNull(UpdateChecker.parseLatest(release.replace("\"draft\":false", "\"draft\":true"), ".apk"))
    }

    @Test fun noReleaseOrGarbageMeansNoUpdate() {
        assertNull(UpdateChecker.parseLatest("{}", ".apk"))
        assertNull(UpdateChecker.parseLatest("""{"tag_name":"v2.0","assets":[]}""", ".apk"))
    }

    @Test fun comparesVersionsNumerically() {
        assertTrue(UpdateChecker.isNewer("1.5", "1.4"))
        assertTrue(UpdateChecker.isNewer("1.10", "1.9"))
        assertTrue(UpdateChecker.isNewer("v2.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewer("1.4.1", "1.4.0"))
        assertFalse(UpdateChecker.isNewer("1.4", "1.4.0"))
        assertFalse(UpdateChecker.isNewer("1.4.0", "1.4"))
        assertFalse(UpdateChecker.isNewer("1.3", "1.4"))
    }
}
