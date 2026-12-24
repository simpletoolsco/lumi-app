package com.crisp.status

import android.content.Context
import android.telephony.TelephonyManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/**
 * Lumi's own language, separate from the phone's. All text in the code is English and goes
 * through [L]; other languages are assets/lang/<code>.json, mapping each English line to its
 * translation. A line missing from a file simply shows in English. To add a language: add its
 * json file and one entry in [options].
 */
object Lang {
  /** Code to the language's own name, as shown in the picker. */
  val options = listOf("en" to "English", "ms" to "Bahasa Melayu", "id" to "Bahasa Indonesia")

  private lateinit var app: Context
  private val prefs get() = app.getSharedPreferences("crisp", Context.MODE_PRIVATE)
  var code by mutableStateOf("en"); private set
  private var dict by mutableStateOf<Map<String, String>>(emptyMap())

  /** True once the user has picked a language on the first-open screen. */
  var chosen by mutableStateOf(false); private set

  fun init(ctx: Context) {
    app = ctx.applicationContext
    chosen = prefs.contains("lang")
    use(prefs.getString("lang", null) ?: suggested())
  }

  /** The language to highlight first, from the SIM's country: Indonesia, Malaysia or Brunei, else English. */
  fun suggested(): String {
    val tm = app.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    val c = (tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: tm?.networkCountryIso ?: "").lowercase()
    return when (c) { "id" -> "id"; "my", "bn" -> "ms"; else -> "en" }
  }

  /** Shows Lumi in [c] right away; [save] makes it Lumi's language from now on. */
  fun use(c: String, save: Boolean = false) {
    code = if (options.any { it.first == c }) c else "en"
    dict = if (code == "en") emptyMap() else try {
      val o = JSONObject(app.assets.open("lang/$code.json").bufferedReader().readText())
      o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: Exception) { emptyMap() }
    if (save) { prefs.edit().putString("lang", code).apply(); chosen = true }
  }

  fun tr(s: String) = dict[s] ?: s
}

/** Lumi's text in the chosen language. {name} placeholders are filled from [args]. */
fun L(s: String, vararg args: Pair<String, Any?>): String {
  var t = Lang.tr(s)
  for ((k, v) in args) t = t.replace("{$k}", v.toString())
  return t
}
