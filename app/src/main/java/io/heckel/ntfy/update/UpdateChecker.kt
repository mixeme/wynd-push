package io.heckel.ntfy.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.heckel.ntfy.BuildConfig
import io.heckel.ntfy.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Self-update for the standard (GitHub) build only.
 *
 * The APK is downloaded from the project's GitHub release and accepted only
 * when its SHA-256 (when the release carries a digest) matches and its signing
 * certificate is the same as the one the installed app is signed with. The
 * play build does not call this: the store updates it.
 */
object UpdateChecker {
    const val REPOSITORY = "mixeme/wynd-push"
    private const val USER_AGENT = "WyndPush"
    private const val RELEASES_URL = "https://api.github.com/repos/$REPOSITORY/releases?per_page=20"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    class UpdateError(message: String, cause: Throwable? = null) : Exception(message, cause)

    /** Newest release newer than [currentVersionCode], or null. */
    suspend fun check(currentVersionCode: Long = BuildConfig.VERSION_CODE.toLong()): ReleaseInfo? =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(RELEASES_URL)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/vnd.github+json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw UpdateError("GitHub ${response.code}")
                val body = response.body?.string() ?: throw UpdateError("Empty response")
                ReleaseParser.parseReleases(body, currentVersionCode)
            }
        }

    /**
     * Downloads the release APK into the cache and verifies it. The returned
     * file is ready for [install].
     */
    suspend fun download(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "wynd-push-${release.versionCode}.apk")
        val request = Request.Builder()
            .url(release.apkUrl)
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw UpdateError("Download ${response.code}")
            val body = response.body ?: throw UpdateError("Empty APK")
            val total = body.contentLength()
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        onProgress(done, total)
                    }
                }
            }
        }
        val actual = ReleaseParser.sha256(target.readBytes())
        if (release.sha256 != null && !release.sha256.equals(actual, ignoreCase = true)) {
            target.delete()
            throw UpdateError("APK checksum does not match")
        }
        if (certificateSha256(context) != certificateSha256(context, target)) {
            target.delete()
            throw UpdateError("APK is not signed by the installed app key")
        }
        Log.i(TAG, "Update ${release.version} downloaded and verified")
        target
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openInstallPermission(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri()))
        } catch (error: RuntimeException) {
            Log.w(TAG, "Cannot open unknown-sources settings", error)
        }
    }

    /** SHA-256 of the installed app certificate, or of [apk] when given. */
    fun certificateSha256(context: Context, apk: File? = null): String? {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Archive info needs GET_SIGNATURES as a fallback on some Android 10 builds.
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = if (apk == null) {
            manager.getPackageInfo(context.packageName, flags)
        } else {
            manager.getPackageArchiveInfo(apk.absolutePath, flags)
        } ?: return null
        val signature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.firstOrNull()
                // getPackageArchiveInfo may leave signingInfo empty; signatures still work.
                ?: @Suppress("DEPRECATION") info.signatures?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()
        } ?: return null
        return ReleaseParser.sha256(signature.toByteArray())
    }

    private const val TAG = "WyndPushUpdate"
}
