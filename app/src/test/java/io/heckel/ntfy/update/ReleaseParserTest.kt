package io.heckel.ntfy.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseParserTest {
    @Test
    fun versionCodeFollowsSigningScheme() {
        assertEquals(1000L, ReleaseParser.versionCode("0.1.0"))
        assertEquals(1002003L, ReleaseParser.versionCode("1.2.3"))
        assertNull(ReleaseParser.versionCode("1.2"))
        assertNull(ReleaseParser.versionCode("1.2.1000"))
        assertNull(ReleaseParser.versionCode("v1.2.3"))
    }

    @Test
    fun picksNewestInstallableRelease() {
        val json = """
            [
              {"tag_name":"push-v0.1.2","draft":false,"prerelease":false,
               "html_url":"https://example/0.1.2","body":"notes 2",
               "assets":[{"name":"wynd-push.apk","browser_download_url":"https://example/a2.apk",
                          "digest":"sha256:ABCDEF"}]},
              {"tag_name":"push-v0.1.1","draft":false,"prerelease":false,
               "html_url":"https://example/0.1.1",
               "assets":[{"name":"wynd-push.apk","browser_download_url":"https://example/a1.apk"}]}
            ]
        """.trimIndent()
        val release = ReleaseParser.parseReleases(json, 1000L)
        assertEquals("0.1.2", release?.version)
        assertEquals(1002L, release?.versionCode)
        assertEquals("https://example/a2.apk", release?.apkUrl)
        assertEquals("abcdef", release?.sha256)
        assertEquals("notes 2", release?.notes)
    }

    @Test
    fun ignoresDraftsPrereleasesAndOlder() {
        val json = """
            [
              {"tag_name":"push-v0.2.0","draft":true,"prerelease":false,
               "html_url":"https://example/draft",
               "assets":[{"name":"wynd-push.apk","browser_download_url":"https://example/d.apk"}]},
              {"tag_name":"push-v0.1.9","draft":false,"prerelease":true,
               "html_url":"https://example/pre",
               "assets":[{"name":"wynd-push.apk","browser_download_url":"https://example/p.apk"}]},
              {"tag_name":"push-v0.1.0","draft":false,"prerelease":false,
               "html_url":"https://example/same",
               "assets":[{"name":"wynd-push.apk","browser_download_url":"https://example/s.apk"}]}
            ]
        """.trimIndent()
        assertNull(ReleaseParser.parseReleases(json, 1000L))
    }

    @Test
    fun ignoresReleaseWithoutSignedAssetOrTag() {
        val json = """
            [
              {"tag_name":"push-v0.2.0","draft":false,"prerelease":false,
               "html_url":"https://example/no-apk",
               "assets":[{"name":"wynd-push-unsigned.apk","browser_download_url":"https://example/u.apk"}]},
              {"tag_name":"other-v9.9.9","draft":false,"prerelease":false,
               "html_url":"https://example/other",
               "assets":[{"name":"wynd-push.apk","browser_download_url":"https://example/o.apk"}]}
            ]
        """.trimIndent()
        assertNull(ReleaseParser.parseReleases(json, 1000L))
    }

    @Test
    fun sha256IsLowercaseHex() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            ReleaseParser.sha256("abc".toByteArray())
        )
    }
}
