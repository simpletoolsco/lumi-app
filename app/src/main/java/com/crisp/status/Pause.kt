package com.crisp.status

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * A way to stop posting in every copy of Lumi at once, for the day WhatsApp changes something that could put accounts
 * at risk. It reads one small public file and sends nothing about the user. If the file can't be read, posting works
 * as normal, unless a pause was seen in the last day.
 *
 * {"play":{"pauseUpTo":0},"p1":{"pauseUpTo":0},"why":{"en":"","ms":"","id":""}}
 * Copies with a version code up to pauseUpTo are paused, so a fixed update starts working by itself.
 */
object Pause {
  private const val FEED = "https://simpletoolsco.github.io/lumi/status.json"
  private const val KEEP = 24 * 3600_000L
  private const val MAX_BYTES = 8 * 1024

  /** What to tell the user, or null when posting is allowed. */
  val why = MutableStateFlow<String?>(null)
  private var lastCheck = 0L
  val stale get() = System.currentTimeMillis() - lastCheck !in 0 until 10 * 60_000L

  private fun prefs(ctx: Context) = ctx.getSharedPreferences("pause", Context.MODE_PRIVATE)

  /** Uses the last answer, without the network. */
  fun load(ctx: Context): String? {
    val p = prefs(ctx)
    val fresh = System.currentTimeMillis() - p.getLong("at", 0) in 0 until KEEP
    why.value = if (fresh) read(ctx, p.getString("file", null)) else null
    return why.value
  }

  /** Asks for the latest answer. Takes a few seconds at most. */
  suspend fun check(ctx: Context): String? {
    val text = withContext(Dispatchers.IO) { fetch() } ?: return load(ctx)
    lastCheck = System.currentTimeMillis()
    prefs(ctx).edit().putString("file", text).putLong("at", lastCheck).apply()
    why.value = read(ctx, text)
    return why.value
  }

  private fun fetch(): String? = try {
    val c = (URL(FEED).openConnection() as HttpURLConnection).apply {
      connectTimeout = 4000; readTimeout = 4000; instanceFollowRedirects = false; useCaches = false
    }
    try {
      when (c.responseCode) {
        200 -> c.inputStream.use { i ->
          val b = ByteArray(MAX_BYTES); var n = 0
          while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }
          String(b, 0, n).also { JSONObject(it) }        // not valid: treated as unreachable
        }
        404 -> "{}"
        else -> null
      }
    } finally { c.disconnect() }
  } catch (_: Exception) { null }

  private fun read(ctx: Context, text: String?): String? = try {
    val o = JSONObject(text ?: "{}")
    val upTo = o.optJSONObject(if (ctx.packageName == "app.lumi.status") "play" else "p1")?.optLong("pauseUpTo", 0) ?: 0
    val mine = ctx.packageManager.getPackageInfo(ctx.packageName, 0).let { if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong() }
    if (mine > upTo) null
    else o.optJSONObject("why")?.optString(Lang.code)?.trim()?.take(240)?.takeIf { it.isNotEmpty() }
      ?: L("Posting is paused for now. WhatsApp changed something, and we want to be sure Lumi is safe to use first. Please check back soon.")
  } catch (_: Exception) { null }
}
