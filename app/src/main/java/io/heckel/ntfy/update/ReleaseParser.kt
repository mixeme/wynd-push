package io.heckel.ntfy.update

import com.google.gson.JsonParser
import java.security.MessageDigest

/**
 * GitHub release of the deliverer (`mixeme/wynd-push`, tag `push-vX.Y.Z`).
 *
 * The release is chosen by [parseReleases]: drafts and prereleases are
 * skipped, the tag must be `push-v…`, and the signed asset must be present.
 * A release is newer only when its versionCode (the same formula as the
 * signing tool: X·1 000 000 + Y·1 000 + Z) is greater than the installed one.
 */
data class ReleaseInfo(
    val version: String,
    val versionCode: Long,
    val apkUrl: String,
    val pageUrl: String,
    val sha256: String?,
    val notes: String?
)

object ReleaseParser {
    private const val TAG_PREFIX = "push-v"
    private const val APK_NAME = "wynd-push.apk"

    /** Version name → versionCode, same rule as `internal/signing`. */
    fun versionCode(version: String): Long? {
        val parts = version.split('.')
        if (parts.size != 3) return null
        val nums = LongArray(3)
        for ((index, part) in parts.withIndex()) {
            val number = part.toLongOrNull() ?: return null
            if (number < 0) return null
            if (index > 0 && part != number.toString()) return null
            nums[index] = number
        }
        if (nums[1] > 999 || nums[2] > 999) return null
        val code = nums[0] * 1_000_000 + nums[1] * 1_000 + nums[2]
        return if (code in 1..2_100_000_000L) code else null
    }

    /**
     * Newest installable release, or null when there is nothing newer.
     * [json] is the GitHub `/releases` array.
     */
    fun parseReleases(json: String, currentVersionCode: Long): ReleaseInfo? {
        val releases = try {
            JsonParser.parseString(json).asJsonArray
        } catch (_: RuntimeException) {
            return null
        }
        var newest: ReleaseInfo? = null
        for (element in releases) {
            val release = try { element.asJsonObject } catch (_: RuntimeException) { continue }
            if (release.get("draft")?.asBoolean == true) continue
            if (release.get("prerelease")?.asBoolean == true) continue
            val tag = release.get("tag_name")?.asString ?: continue
            if (!tag.startsWith(TAG_PREFIX)) continue
            val version = tag.removePrefix(TAG_PREFIX)
            val code = versionCode(version) ?: continue
            if (code <= currentVersionCode) continue
            val assets = release.getAsJsonArray("assets") ?: continue
            var apkUrl: String? = null
            var digest: String? = null
            for (assetElement in assets) {
                val asset = try { assetElement.asJsonObject } catch (_: RuntimeException) { continue }
                val name = asset.get("name")?.asString ?: continue
                if (name == APK_NAME) {
                    apkUrl = asset.get("browser_download_url")?.asString
                    digest = asset.get("digest")?.asString?.removePrefix("sha256:")
                }
            }
            if (apkUrl == null) continue
            val pageUrl = release.get("html_url")?.asString ?: continue
            val notes = release.get("body")?.asString
            val info = ReleaseInfo(version, code, apkUrl, pageUrl, digest?.lowercase(), notes)
            if (newest == null || info.versionCode > newest.versionCode) newest = info
        }
        return newest
    }

    /** SHA-256 of the downloaded file, as lowercase hex. */
    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
