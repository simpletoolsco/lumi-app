package com.crisp.status

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A newer Lumi published on the updates page. */
data class Update(val versionCode: Long, val versionName: String, val notes: String, val apkUrl: String, val size: Long, val sha256: String)

/**
 * Checks for a newer Lumi and installs it. Only the official app does this: UPDATE_FEED is empty in every other
 * build (see app/build.gradle.kts), and then nothing here ever runs. The address points at a version.json.
 */
object Updater {
  private const val FEED = BuildConfig.UPDATE_FEED
  val on get() = FEED.isNotEmpty()

  fun installedVersion(ctx: Context): Long {
    val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
    return if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()
  }

  private fun open(url: String): HttpURLConnection {
    var u = URL(url)
    repeat(5) {                                   // follow GitHub's redirects to its file servers
      val c = u.openConnection() as HttpURLConnection
      c.instanceFollowRedirects = false
      c.connectTimeout = 15_000; c.readTimeout = 30_000
      c.setRequestProperty("User-Agent", "lumi-updater")
      if (c.responseCode in 300..399) {
        u = URL(u, c.getHeaderField("Location")); c.disconnect()
        if (!u.protocol.equals("https", true)) throw IOException("Insecure redirect")   // never follow http
      } else return c
    }
    throw IOException("Too many redirects")
  }

  /** The newer version, or null if this one is the newest (or the page can't be reached). */
  suspend fun check(ctx: Context): Update? = withContext(Dispatchers.IO) {
    try {
      val c = open(FEED)
      if (c.responseCode != 200) return@withContext null
      val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
      val u = Update(o.getLong("versionCode"), o.getString("versionName"), o.optString("notes"),
        o.getString("apk"), o.optLong("size"), o.optString("sha256").lowercase())
      if (u.versionCode > installedVersion(ctx)) u else null
    } catch (_: Exception) { null }
  }

  /** Downloads and checks the new APK. [onProgress] gets 0..1. */
  suspend fun download(ctx: Context, u: Update, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
    val dir = File(ctx.cacheDir, "update").apply { deleteRecursively(); mkdirs() }
    val f = File(dir, "lumi-${u.versionName}.apk")
    val c = open(u.apkUrl)
    if (c.responseCode != 200) throw IOException(L("Couldn't download the update."))
    val total = if (u.size > 0) u.size else c.contentLengthLong
    val md = MessageDigest.getInstance("SHA-256")
    c.inputStream.use { i ->
      f.outputStream().use { o ->
        val buf = ByteArray(1 shl 16); var done = 0L
        while (true) {
          val n = i.read(buf); if (n < 0) break
          o.write(buf, 0, n); md.update(buf, 0, n); done += n
          if (total > 0) onProgress((done.toFloat() / total).coerceAtMost(1f))
        }
      }
    }
    val hash = md.digest().joinToString("") { "%02x".format(it) }
    // Fail closed: an update with no checksum, or a wrong one, is never installed.
    if (u.sha256.isEmpty() || hash != u.sha256) { f.delete(); throw IOException(L("The download couldn't be verified. Try again.")) }
    f
  }

  /** Android needs a one time "allow installs from Lumi" before it shows the install screen. */
  fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

  fun allowInstallsIntent(ctx: Context) =
    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  fun installIntent(ctx: Context, apk: File): Intent {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
    return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
  }
}
