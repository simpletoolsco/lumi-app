package com.crisp.status

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

class CrispApp : Application() {
  lateinit var studio: Studio
  override fun onCreate() { super.onCreate(); Lang.init(this); studio = Studio(this) }
}

enum class Phase { Starting, Link, Home, Broken }

data class Picked(val file: File, val info: VideoInfo, val preview: Bitmap?, val plan: Plan, val edit: Edit = Edit()) {
  /** The video as it will be posted, after edits. [info] is always the file itself. */
  val out = info.with(edit)
}

sealed interface Aud {
  data object Loading : Aud
  data class Ready(val kind: String, val title: String, val emoji: String, val count: Int, val names: List<String>) : Aud
  data class Failed(val message: String) : Aud
}

data class Progress(val text: String, val fraction: Float? = null, val done: Boolean = false, val error: String? = null, val sending: Boolean = false, val chat: Boolean = false) {
  val running get() = !done && error == null
}

data class PostItem(
  val id: String, val at: Long, val title: String, val emoji: String, val count: Int,
  val width: Int, val height: Int, val fps: Double, val thumb: String?,
)

/** All app state and actions. Lives as long as the app process. */
/** How much of the video the settings preview converts. */
const val SAMPLE_MS = 5_000L

class Studio(private val ctx: Context) {
  val engine = Engine(ctx)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  val phase = MutableStateFlow(Phase.Starting)
  val fatal = MutableStateFlow<String?>(null)
  val pairingCode = MutableStateFlow<String?>(null)
  val linkBusy = MutableStateFlow(false)
  val linkStatus = MutableStateFlow<String?>(null)
  val linkError = MutableStateFlow<String?>(null)
  val picked = MutableStateFlow<Picked?>(null)
  val picking = MutableStateFlow(false)
  val audience = MutableStateFlow<Aud>(Aud.Loading)
  val caption = MutableStateFlow("")
  val progress = MutableStateFlow<Progress?>(null)
  val posts = MutableStateFlow<List<PostItem>>(emptyList())
  val notice = MutableStateFlow<String?>(null)
  /** True while the editor is open on the picked video. */
  val editing = MutableStateFlow(false)
  val showPosts = MutableStateFlow(false)
  val showHelp = MutableStateFlow(false)
  val showSettings = MutableStateFlow(false)

  /** Bottom tabs: "upload", "posts" or "settings". */
  fun openTab(tab: String) {
    showPosts.value = tab == "posts"; showSettings.value = tab == "settings"
    if (tab == "posts") loadPosts()
  }
  val deleting = MutableStateFlow<String?>(null)
  /** "online", "connecting" or "offline" */
  val connection = MutableStateFlow("connecting")
  val me = MutableStateFlow<String?>(null)
  private var linkCancelled = false

  /** A newer crisp on the updates page, if there is one. */
  val update = MutableStateFlow<Update?>(null)
  /** Download progress 0..1 while an update downloads, otherwise null. */
  val updateProgress = MutableStateFlow<Float?>(null)
  val updateError = MutableStateFlow<String?>(null)
  private var lastUpdateCheck = 0L

  private val prefs = ctx.getSharedPreferences("crisp", Context.MODE_PRIVATE)
  /** Linked to a WhatsApp account. People can look around and pick videos first; posting needs it. */
  val linked = MutableStateFlow(prefs.getBoolean("linked", false))
  /** The link screens are open: once by themselves on a first open, then whenever someone tries to post unlinked. */
  val showLink = MutableStateFlow(!prefs.getBoolean("linked", false) && !prefs.getBoolean("linkLater", false))
  fun askLink() { showLink.value = true }
  fun linkLater() {
    prefs.edit().putBoolean("linkLater", true).apply(); showLink.value = false
    if (linkBusy.value || pairingCode.value != null) cancelLink()
  }
  private fun setUnlinked() {
    prefs.edit().putBoolean("linked", false).apply(); linked.value = false; connection.value = "unlinked"; phase.value = Phase.Home
  }
  /** Biggest size to post at: 1080, 1440 (2K) or 2160 (4K). Remembered between posts. */
  val quality = MutableStateFlow(prefs.getInt("quality", 1080))

  /** Highest frame rate to keep: 30, 60, 90, 120 or 1000 (as filmed). */
  val proFps = MutableStateFlow(prefs.getInt("proFps", 1000))

  private fun planFor(info: VideoInfo, e: Edit = Edit()) = Video.plan(info.with(e), quality.value, proFps.value.toDouble(), !e.none)
  /** Switches Lumi's language, and rewrites the plan line that was made in the old one. */
  fun setLanguage(code: String, save: Boolean) {
    Lang.use(code, save)
    picked.value?.let { picked.value = it.copy(plan = planFor(it.info, it.edit)) }
    if (progress.value?.running != true) refreshSample()
  }

  private fun replan() { picked.value?.let { picked.value = it.copy(plan = planFor(it.info, it.edit)) }; refreshSample() }

  // ---------- preview at the chosen settings ----------
  /** The first few seconds converted exactly as they'll be posted, or null to play the original. */
  val sample = MutableStateFlow<File?>(null)
  val sampleBusy = MutableStateFlow(false)
  private var sampleJob: kotlinx.coroutines.Job? = null
  private val samples get() = File(ctx.cacheDir, "samples")
  private val inbox = Inbox(File(ctx.noBackupFilesDir, "in"))

  private fun refreshSample() {
    sampleJob?.cancel(); sampleBusy.value = false; sample.value = null
    val p = picked.value ?: return
    val pl = p.plan
    if (!pl.convert) return                     // posts as is: the original is the preview
    val out = File(samples.apply { mkdirs() }, "s_${pl.outW}x${pl.outH}_${pl.outFps ?: 0}_${pl.mark}_${Integer.toHexString(p.edit.hashCode())}.mp4")
    if (out.length() > 0) { sample.value = out; return }   // already made for these settings
    sampleJob = scope.launch {
      sampleBusy.value = true
      val tmp = File(samples, "making.mp4").apply { delete() }
      try {
        Video.transcode(ctx, p.file, tmp, p.edit.startMs, p.edit.startMs + minOf(p.out.durationMs, SAMPLE_MS), pl.outW, pl.outH, p.info.fps, pl.outFps, pl.mark, p.edit) {}
        if (tmp.renameTo(out) && picked.value?.plan == pl) sample.value = out
      } catch (e: kotlinx.coroutines.CancellationException) { throw e
      } catch (_: Exception) {                  // no sample: the original still plays
      } finally { sampleBusy.value = false }
    }
  }

  private fun dropSamples() { sampleJob?.cancel(); sampleBusy.value = false; sample.value = null; samples.deleteRecursively() }

  fun setQuality(q: Int) {
    quality.value = q; prefs.edit().putInt("quality", q).apply(); replan()
  }

  fun setFps(cap: Int) {
    proFps.value = cap; prefs.edit().putInt("proFps", cap).apply(); replan()
  }
  private var downloaded: java.io.File? = null

  init {
    inbox.clear(); File(ctx.cacheDir, "in").deleteRecursively()   // before 2.2 the copies lived in the cache
    scope.launch { engine.events.collect(::onEvent) }
    start()
    if (Updater.on) scope.launch { while (true) { checkUpdate(force = true); kotlinx.coroutines.delay(3 * 3600_000L) } }
  }

  /** Looks for a newer crisp. Without [force] it checks at most every 30 minutes. */
  fun checkUpdate(force: Boolean = false) {
    if (!Updater.on) return
    val now = System.currentTimeMillis()
    if (!force && now - lastUpdateCheck < 30 * 60_000L) return
    lastUpdateCheck = now
    scope.launch { Updater.check(ctx)?.let { update.value = it } }
  }

  /** Downloads the update and opens Android's installer. */
  fun installUpdate() {
    val u = update.value ?: return
    if (updateProgress.value != null) return
    if (!Updater.canInstall(ctx)) { ctx.startActivity(Updater.allowInstallsIntent(ctx)); return }
    scope.launch {
      updateError.value = null
      try {
        val f = downloaded?.takeIf { it.exists() && it.name == "lumi-${u.versionName}.apk" } ?: run {
          updateProgress.value = 0f
          Updater.download(ctx, u) { updateProgress.value = it }.also { downloaded = it }
        }
        ctx.startActivity(Updater.installIntent(ctx, f))
      } catch (e: Exception) {
        updateError.value = e.message ?: L("Couldn't download the update. Check your internet and try again.")
      } finally { updateProgress.value = null }
    }
  }

  fun start() {
    scope.launch {
      fatal.value = null
      // Linked last time: show home right away and let the engine catch up behind it,
      // instead of holding a loading screen while Node and Baileys start.
      if (prefs.getBoolean("linked", false)) { me.value = prefs.getString("me", null); connection.value = "connecting"; phase.value = Phase.Home }
      else { connection.value = "unlinked"; phase.value = Phase.Home }   // not linked: look around while the engine starts
      try {
        val s = engine.call("state", JSONObject().put("rest", Pause.load(ctx) != null)) as JSONObject
        checkPause()
        me.value = s.optString("me").takeIf { it.isNotEmpty() && it != "null" }
        if (s.optBoolean("online")) connection.value = "online"
        if (s.optBoolean("linked")) enterHome() else setUnlinked()
      } catch (e: Exception) {
        fatal.value = e.message; phase.value = Phase.Broken
      }
    }
  }

  /** Called when the app comes back on screen: the phone may have frozen the connection meanwhile. */
  fun onResume() {
    checkUpdate()
    if (phase.value != Phase.Home || !linked.value) return
    if (Pause.stale) checkPause()
    if (audience.value is Aud.Failed) refreshAudience()
    if (connection.value == "online") return
    scope.launch { try { engine.call("state", JSONObject().put("rest", Pause.why.value != null), timeoutMs = 20_000) } catch (_: Exception) {} }
  }

  /** Looks for a pause in the background, and stops or restarts the WhatsApp side when that changes. */
  private fun checkPause() {
    scope.launch {
      val before = Pause.why.value
      val now = Pause.check(ctx)
      if ((before == null) == (now == null) || progress.value?.running == true || linkBusy.value) return@launch
      if (now != null) try { engine.call("rest", timeoutMs = 15_000) } catch (_: Exception) {}
      if (phase.value == Phase.Home && linked.value) refreshAudience()
    }
  }

  /** The one-time "delete in Lumi, not WhatsApp" note shown before the first post. */
  val deleteTipSeen get() = prefs.getBoolean("deleteTip", false)
  fun markDeleteTip() { prefs.edit().putBoolean("deleteTip", true).apply() }

  private fun enterHome() {
    prefs.edit().putBoolean("linked", true).putString("me", me.value).apply()
    linked.value = true; showLink.value = false
    phase.value = Phase.Home
    loadPosts(); refreshAudience()
  }

  private fun onEvent(o: JSONObject) {
    when (o.optString("event")) {
      "pairingCode" -> pairingCode.value = o.optString("code")
      "linked" -> linkStatus.value = L("Linked. Getting your contacts and status privacy…")
      "connection" -> when (o.optString("state")) {
        "loggedOut" -> { setUnlinked(); pairingCode.value = null; posts.value = emptyList(); me.value = null }
        "online" -> { connection.value = "online"; o.optString("me").takeIf { it.isNotEmpty() && it != "null" }?.let { me.value = it } }
        "connecting" -> if (connection.value != "online") connection.value = "connecting"
        "offline" -> connection.value = "offline"
      }
      "exited" -> connection.value = "offline"
      "postsChanged" -> loadPosts()
      "stage" -> progress.value?.takeIf { it.running }?.let {
        val part = if (o.optInt("parts", 1) > 1) " " + L("{k} of {n}", "k" to o.optInt("part"), "n" to o.optInt("parts")) else ""
        progress.value = Progress(
          when (o.optString("stage")) {
            "audience" -> L("Checking who can see it")
            "upload" -> L("Uploading") + part
            else -> L("Sending") + part
          }, sending = o.optString("stage") == "send"
        )
      }
    }
  }

  // ---------- linking ----------
  fun link(phone: String) {
    if (linkBusy.value) return
    scope.launch {
      linkBusy.value = true; linkError.value = null; linkStatus.value = null; pairingCode.value = null; linkCancelled = false
      Pause.check(ctx)?.let { linkError.value = it; linkBusy.value = false; return@launch }
      PostService.start(ctx, L("Linking to WhatsApp"))
      try {
        engine.call("link", JSONObject().put("phone", phone), timeoutMs = 10 * 60_000)
        pairingCode.value = null; linkStatus.value = null
        enterHome()
      } catch (e: Exception) {
        if (!linkCancelled) linkError.value = e.message
        pairingCode.value = null
      } finally { linkBusy.value = false; PostService.stop(ctx) }
    }
  }

  /** Back out of a pairing in progress, e.g. after typing the wrong number. */
  fun cancelLink() {
    linkCancelled = true
    pairingCode.value = null; linkStatus.value = null; linkError.value = null
    scope.launch { try { engine.call("cancelLink", timeoutMs = 15_000) } catch (_: Exception) {} }
  }

  // ---------- audience ----------
  fun refreshAudience() {
    scope.launch {
      audience.value = Aud.Loading
      if (Pause.why.value != null) Pause.check(ctx)
      Pause.why.value?.let { audience.value = Aud.Failed(it); return@launch }
      audience.value = try { parseAudience(engine.call("audience", timeoutMs = 120_000) as JSONObject) }
      catch (e: Exception) { Aud.Failed(e.message ?: L("Couldn't check your status privacy.")) }
    }
  }

  private fun parseAudience(o: JSONObject): Aud.Ready {
    val names = o.optJSONArray("names") ?: JSONArray()
    return Aud.Ready(
      o.optString("kind"), o.optString("title"), o.optString("emoji"), o.optInt("count"),
      List(names.length()) { names.getString(it) },
    )
  }

  // ---------- picking ----------
  fun pick(uri: Uri) {
    if (progress.value?.running == true || picking.value) return
    editing.value = false
    scope.launch {
      picking.value = true; progress.value = null; notice.value = null
      try {
        dropSamples()
        val old = picked.value
        picked.value = withContext(Dispatchers.IO) { import(uri) }
        inbox.drop(old?.file)
        refreshSample()
        if (audience.value is Aud.Failed) refreshAudience()
      } catch (e: Exception) {
        notice.value = e.message ?: L("Couldn't open that video.")
        refreshSample()                           // the video picked before this one is still there
      } finally { picking.value = false }
    }
  }

  private fun import(uri: Uri): Picked {
    return inbox.add { f ->
      try {
        (ctx.contentResolver.openInputStream(uri) ?: throw IOException(L("Couldn't open that video.")))
          .use { i -> f.outputStream().use { i.copyTo(it, 1 shl 20) } }
        val info = Video.probe(f)
        Picked(f, info, Video.frame(f, 720), planFor(info))
      } catch (e: IOException) { throw if (almostFull(ctx)) IOException(L(ALMOST_FULL)) else e }   // checked before the half copy is removed
    }
  }

  fun openEditor() {
    if (picked.value == null || picking.value || progress.value?.running == true) return
    sampleJob?.cancel(); sampleBusy.value = false; editing.value = true
  }

  /** Closes the editor and keeps the picked video as it was. */
  fun closeEditor() { editing.value = false; if (sample.value == null) refreshSample() }

  /** Saves what the editor made. The file stays as picked, so every edit can be undone later. */
  fun applyEdit(e: Edit) {
    val p = picked.value ?: return
    if (e == p.edit) { closeEditor(); return }
    editing.value = false
    scope.launch {
      val still = withContext(Dispatchers.IO) { Video.still(p.file, e, 720) } ?: p.preview
      if (picked.value?.info !== p.info) return@launch        // another video was picked meanwhile
      picked.value = p.copy(edit = e, preview = still, plan = planFor(p.info, e)); refreshSample()
    }
  }

  fun clearPick() {
    if (progress.value?.running == true) return
    inbox.drop(picked.value?.file); picked.value = null; caption.value = ""; dropSamples()
    if (progress.value?.done != true) progress.value = null
  }

  fun dismissProgress() { if (progress.value?.running != true) progress.value = null }

  // ---------- posting ----------
  private var postJob: kotlinx.coroutines.Job? = null
  private var postTicket: String? = null
  val cancelling = MutableStateFlow(false)

  /** Stops a post before it goes out. While a part is being sent it's too late, so the button hides then. */
  fun cancelPost() {
    if (progress.value?.running != true || progress.value?.sending == true || cancelling.value) return
    cancelling.value = true
    val t = postTicket
    if (t == null) postJob?.cancel()                 // still on this phone, nothing has been uploaded
    else scope.launch { try { engine.call("cancelPost", JSONObject().put("ticket", t), timeoutMs = 10_000) } catch (_: Exception) {} }
  }

  /** What the last post or send was, so Try again does the same thing. */
  var lastChat = false; private set
  val chatTipSeen get() = prefs.getBoolean("chatTip", false)
  fun markChatTip() = prefs.edit().putBoolean("chatTip", true).apply()

  /** Opens the user's own chat in WhatsApp, where Send to my chat put the video. */
  fun openMyChat() {
    val n = me.value?.filter { it.isDigit() }
    val tries = listOf("com.whatsapp", "com.whatsapp.w4b", null)
    for (pkg in tries) {
      val i = (if (n.isNullOrEmpty()) pkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
        else Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n")).apply { pkg?.let { setPackage(it) } }) ?: continue
      try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {}
    }
  }

  /** toChat: send the video to the user's own Message yourself chat instead, for them to forward to their status. */
  fun post(toChat: Boolean = false) {
    if (!linked.value) { showLink.value = true; return }   // looked around first: link now, then post
    if (picking.value) return                       // a new video is still being copied in
    sampleJob?.cancel(); sampleBusy.value = false   // the encoder is needed for the real thing
    val p = picked.value ?: return
    val a = audience.value as? Aud.Ready
    if (!toChat && (a == null || a.count == 0)) return   // the chat way doesn't need the status audience
    if (progress.value?.running == true) return
    lastChat = toChat
    cancelling.value = false; postTicket = null
    postJob = scope.launch {
      notice.value = null
      PostService.start(ctx, if (toChat) L("Sending to your chat") else L("Posting your status"))
      val temp = mutableListOf<File>()
      try {
        val n = p.plan.parts
        // Anything that would stop the post comes first, before the video is converted.
        progress.value = Progress(L("Getting ready…"))
        if (!p.file.exists()) throw IOException()      // explained below
        Pause.check(ctx)?.let { throw IOException(it) }
        engine.call("canPost", JSONObject().put("count", n), timeoutMs = 60_000)
        val parts: List<Pair<File, Long>> = if (!p.plan.convert) listOf(p.file to p.info.durationMs) else {
          val whole = p.out.durationMs; val from = p.edit.startMs; val each = whole / n
          val clip = n > 1 || from > 0 || p.edit.endMs > 0
          (0 until n).map { k ->
            val out = File(p.file.parentFile, "part_${k + 1}.mp4"); temp += out
            val label = if (n > 1) L("Preparing part {k} of {n}", "k" to k + 1, "n" to n) else L("Preparing video")
            progress.value = Progress(label, 0f)
            val start = k * each
            val end = if (k == n - 1) whole else (k + 1) * each
            Video.transcode(ctx, p.file, out, if (clip) from + start else null, if (clip) from + end else null,
              p.plan.outW, p.plan.outH, p.info.fps, p.plan.outFps, edit = p.edit) { f -> progress.value = Progress(label, f) }
            out to (end - start)
          }
        }
        progress.value = Progress(if (toChat) L("Getting ready…") else L("Checking who can see it"))
        val (w, h) = if (p.plan.convert) p.plan.outW to p.plan.outH else p.info.width to p.info.height
        val thumbs = File(ctx.filesDir, "thumbs").apply { mkdirs() }
        val files = JSONArray()
        withContext(Dispatchers.IO) {
          parts.forEachIndexed { k, (f, ms) ->
            val small = File(f.parentFile, "thumb_$k.jpg").also { temp += it }
            val keep = File(thumbs, "t_${System.currentTimeMillis()}_$k.jpg")
            Video.frame(f, 192)?.let { Video.saveJpeg(it, small, 65) }
            Video.frame(f, 320)?.let { Video.saveJpeg(it, keep, 80) }
            files.put(JSONObject()
              .put("path", f.path)
              .put("thumb", if (small.exists()) small.path else JSONObject.NULL)
              .put("thumbKeep", if (keep.exists()) keep.path else JSONObject.NULL)
              .put("width", w).put("height", h).put("fps", p.plan.outFps ?: p.info.fps).put("seconds", ms / 1000.0))
          }
        }
        val ticket = "p${System.nanoTime()}"; postTicket = ticket
        val r = (if (toChat) engine.call("sendToChat", JSONObject()
          .put("files", files).put("caption", caption.value.trim()).put("ticket", ticket), timeoutMs = 30 * 60_000)
          else engine.call("post", JSONObject()
          .put("files", files).put("caption", caption.value.trim()).put("expectCount", a!!.count).put("ticket", ticket),
          timeoutMs = 30 * 60_000)) as JSONObject
        if (r.optBoolean("cancelled")) {
          val sent = r.optJSONArray("ids")?.length() ?: 0
          progress.value = null
          notice.value = when {
            sent == 0 && toChat -> L("Cancelled. Nothing was sent.")
            sent == 0 -> L("Cancelled. Nothing was posted.")
            toChat -> L("Stopped. {k} of {n} parts were already sent to your chat.", "k" to sent, "n" to n)
            else -> L("Stopped. {k} of {n} parts were already posted. You can delete them in Your posts.", "k" to sent, "n" to n)
          }
          if (sent > 0) loadPosts()
          return@launch
        }
        if (r.optBoolean("audienceChanged")) {
          audience.value = parseAudience(r)
          progress.value = null
          notice.value = L("Your status privacy changed. Check who will see it, then tap Post again.")
          return@launch
        }
        progress.value = if (toChat) Progress(L("Sent to your chat"), 1f, done = true, chat = true)
          else Progress(L("Posted to your status"), 1f, done = true)
        clearPick(); loadPosts()
      } catch (e: kotlinx.coroutines.CancellationException) {
        progress.value = null; notice.value = if (toChat) L("Cancelled. Nothing was sent.") else L("Cancelled. Nothing was posted.")
        throw e
      } catch (e: Exception) {
        val lost = !p.file.exists()
        progress.value = Progress(if (toChat) L("Couldn't send") else L("Couldn't post"), error = if (lost) L("Lumi lost its copy of this video. Please pick it again.") else e.message ?: L("Something went wrong."))
        if (lost) { picked.value = null; dropSamples() }   // trying again can't work, so don't offer it
      } finally {
        temp.forEach { it.delete() }
        postTicket = null; cancelling.value = false
        PostService.stop(ctx)
      }
    }
  }

  // ---------- your posts ----------
  fun loadPosts() {
    scope.launch {
      try {
        val a = engine.call("posts") as JSONArray
        val dayAgo = System.currentTimeMillis() - 24 * 3600_000L
        posts.value = List(a.length()) { a.getJSONObject(it) }
          .map {
            PostItem(it.getString("id"), it.optLong("at"), it.optString("title"), it.optString("emoji"),
              it.optInt("count"), it.optInt("width"), it.optInt("height"), it.optDouble("fps", 0.0),
              it.optString("thumb").takeIf { t -> t.isNotEmpty() && t != "null" })
          }
          .filter { it.at > dayAgo }
      } catch (_: Exception) {}
    }
  }

  fun delete(item: PostItem) {
    if (deleting.value != null) return
    scope.launch {
      deleting.value = item.id
      try {
        engine.call("delete", JSONObject().put("id", item.id))
        item.thumb?.let { File(it).delete() }
        loadPosts()
      } catch (e: Exception) { notice.value = e.message }
      finally { deleting.value = null }
    }
  }

  fun unlink() {
    scope.launch {
      try { engine.call("logout", timeoutMs = 30_000) } catch (_: Exception) {}
      File(ctx.filesDir, "thumbs").deleteRecursively()
      posts.value = emptyList(); showPosts.value = false; inbox.drop(picked.value?.file); picked.value = null; me.value = null
      audience.value = Aud.Loading; connection.value = "connecting"
      setUnlinked()
    }
  }
}

/** Keeps the app alive while a status uploads, even if the screen turns off. */
class PostService : Service() {
  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("post", L("Posting"), NotificationManager.IMPORTANCE_LOW))
    val n = Notification.Builder(this, "post")
      .setSmallIcon(R.drawable.ic_stat)
      .setContentTitle(intent?.getStringExtra("title") ?: L("Working…"))
      .setContentText(L("Lumi keeps running until it's done"))
      .setOngoing(true)
      .build()
    if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    else startForeground(1, n)
    return START_NOT_STICKY
  }

  companion object {
    fun start(ctx: Context, title: String) = try {
      ctx.startForegroundService(Intent(ctx, PostService::class.java).putExtra("title", title)); Unit
    } catch (_: Exception) {}
    fun stop(ctx: Context) { ctx.stopService(Intent(ctx, PostService::class.java)) }
  }
}
