package com.crisp.status

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

class EngineError(message: String) : Exception(message)

/**
 * Runs the bundled Node.js engine (engine.mjs, Baileys) as a child process and talks to it with
 * one JSON object per line. Requests carry an id; anything without an id is an event.
 */
class Engine(private val ctx: Context) {
  private var proc: Process? = null
  private var writer: BufferedWriter? = null
  private var ready: CompletableDeferred<Unit>? = null
  private val nextId = AtomicInteger(1)
  private val pending = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
  private val startLock = Mutex()
  val events = MutableSharedFlow<JSONObject>(extraBufferCapacity = 64)

  private val dir get() = File(ctx.filesDir, "engine")

  /** Unpacks the engine once per app install or update. */
  private fun extract() {
    val stamp = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString()
    val marker = File(dir, ".stamp")
    if (marker.exists() && marker.readText() == stamp) return
    dir.deleteRecursively(); dir.mkdirs()
    val root = dir.canonicalPath + File.separator
    ZipInputStream(ctx.assets.open("engine.zip").buffered(1 shl 16)).use { z ->
      while (true) {
        val e = z.nextEntry ?: break
        val f = File(dir, e.name)
        if (!f.canonicalPath.startsWith(root)) continue
        if (e.isDirectory) f.mkdirs() else {
          f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) }
        }
      }
    }
    File(dir, "openssl.cnf").writeText("")
    marker.writeText(stamp)
  }

  private suspend fun ensure() {
    startLock.withLock {
      if (proc?.isAlive != true) withContext(Dispatchers.IO) { launch() }
    }
    withTimeout(90_000) { ready!!.await() }
  }

  private fun launch() {
    extract()
    val lib = ctx.applicationInfo.nativeLibraryDir
    val pb = ProcessBuilder("$lib/libnode.so", "--max-old-space-size=768", File(dir, "engine.mjs").path)
      .directory(dir)
      .redirectError(File(ctx.filesDir, "engine.log"))
    pb.environment().apply {
      put("LD_LIBRARY_PATH", lib)
      put("HOME", ctx.filesDir.path)
      put("TMPDIR", ctx.cacheDir.path)
      put("NODE_COMPILE_CACHE", File(ctx.cacheDir, "node-cc").path)   // keeps compiled Baileys between opens, so starts are faster
      put("OPENSSL_CONF", File(dir, "openssl.cnf").path)
      put("SSL_CERT_FILE", File(dir, "cacert.pem").path)
      if (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) put("CRISP_DEBUG", "1")
    }
    // The vault key goes over stdin as the first line (see below), not through the environment,
    // so it never sits in /proc/<pid>/environ.
    val keyHex = Vault.keyHex(ctx)
    val p = pb.start()
    val r = CompletableDeferred<Unit>()
    proc = p; ready = r; writer = p.outputStream.bufferedWriter()
    thread(name = "engine-reader", isDaemon = true) {
      try {
        p.inputStream.bufferedReader().forEachLine { line ->
          val o = try { JSONObject(line) } catch (_: Exception) { null } ?: return@forEachLine
          if (o.has("id")) pending.remove(o.getInt("id"))?.complete(o)
          else {
            if (o.optString("event") == "ready") r.complete(Unit)
            events.tryEmit(o)
          }
        }
      } catch (_: Exception) {}
      val gone = JSONObject().put("ok", false).put("error", L("The engine stopped. Try again."))
      pending.values.forEach { it.complete(gone) }
      pending.clear()
      r.completeExceptionally(EngineError(L("The engine couldn't start.")))
      events.tryEmit(JSONObject().put("event", "exited"))
    }
    // Hand the engine its vault key before anything else. It migrates files and emits "ready" once set.
    synchronized(this@Engine) {
      writer!!.apply { write(JSONObject().put("cmd", "init").put("key", keyHex).toString()); newLine(); flush() }
    }
  }

  /** Sends a command and returns its result (a JSONObject or JSONArray). */
  suspend fun call(cmd: String, args: JSONObject = JSONObject(), timeoutMs: Long = 120_000): Any? {
    ensure()
    val id = nextId.getAndIncrement()
    val answer = CompletableDeferred<JSONObject>()
    pending[id] = answer
    withContext(Dispatchers.IO) {
      synchronized(this@Engine) {
        writer!!.apply {
          write(JSONObject().put("id", id).put("cmd", cmd).put("args", args).toString())
          newLine(); flush()
        }
      }
    }
    val r = withTimeoutOrNull(timeoutMs) { answer.await() }
      ?: run { pending.remove(id); throw EngineError(L("WhatsApp didn't answer in time. Try again.")) }
    if (!r.optBoolean("ok")) {
      val args = r.optJSONObject("args")
      throw EngineError(L(r.optString("error", "Something went wrong."), *(args?.keys()?.asSequence()?.map { it to args.get(it) }?.toList() ?: emptyList()).toTypedArray()))
    }
    return r.opt("result")
  }
}
