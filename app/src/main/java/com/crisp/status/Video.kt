package com.crisp.status

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.content.res.ResourcesCompat
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.LanczosResample
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.common.util.Clock
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** width/height are as the video is shown (rotation applied). */
data class VideoInfo(
  val width: Int, val height: Int, val fps: Double, val durationMs: Long, val size: Long,
  val videoMime: String, val audioMime: String?,
)

/** What has to happen before posting. Statuses are at most 90 s. [tier] is the biggest size the source allows: 1080, 1440 or 2160. */
data class Plan(val convert: Boolean, val outW: Int, val outH: Int, val parts: Int, val note: String, val tier: Int = 1080, val outFps: Double? = null, val mark: Boolean = false) {
  /** Free posts: always re-encode so the small Lumi mark can be drawn in. */
  fun withMark() = copy(convert = true, mark = true,
    note = if (convert) "$note · " + L("small Lumi mark") else L("Full quality · small Lumi mark"))
}

const val PART_MS = 90_000L

/** The "Original" choice: the picked file goes out untouched. Bigger than any real size, so it sorts last. */
const val ORIGINAL = 9999

const val ALMOST_FULL = "Your phone is almost full. Free up some space, then try again."
/** Under 50 MB free, so a failed copy or conversion is most likely about space. */
fun almostFull(ctx: Context) = ctx.filesDir.usableSpace < 50_000_000L

object Video {
  fun probe(f: File): VideoInfo {
    val ex = MediaExtractor()
    var video: MediaFormat? = null
    var audioMime: String? = null
    try {
      ex.setDataSource(f.path)
      for (i in 0 until ex.trackCount) {
        val fm = ex.getTrackFormat(i)
        val m = fm.getString(MediaFormat.KEY_MIME) ?: continue
        if (m.startsWith("video/") && video == null) video = fm
        else if (m.startsWith("audio/") && audioMime == null) audioMime = m
      }
    } catch (e: Exception) { throw IOException(L("That file isn't a video Lumi can read.")) }
    finally { ex.release() }
    val vf = video ?: throw IOException(L("That file has no video in it."))
    val r = MediaMetadataRetriever()
    try {
      r.setDataSource(f.path)
      var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: vf.getInteger(MediaFormat.KEY_WIDTH)
      var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: vf.getInteger(MediaFormat.KEY_HEIGHT)
      val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
      if (rot % 180 != 0) { val t = w; w = h; h = t }
      val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      val frames = if (Build.VERSION.SDK_INT >= 28)
        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull() else null
      val fps = when {
        frames != null && frames > 0 && dur > 0 -> frames * 1000.0 / dur
        vf.containsKey(MediaFormat.KEY_FRAME_RATE) ->
          try { vf.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble() } catch (_: Exception) { vf.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble() }
        else -> 30.0
      }
      return VideoInfo(w, h, fps, dur, f.length(), vf.getString(MediaFormat.KEY_MIME)!!, audioMime)
    } finally { r.release() }
  }

  /** [maxShort] is the chosen size: 1080, 1440 (2K) or 2160 (4K). */
  /** [maxFps] lowers the frame rate (free users post at 30 fps). */
  private const val MAX_LONG = 4096.0
  // Free tier mark sizes, as a share of the video's short side. The preview (Ui.PreviewMark) uses the same numbers.
  const val MARK_LUMI = 0.075f
  const val MARK_HD = 0.032f
  const val MARK_EDGE = 0.03f

  /** How many statuses a video of [ms] becomes. */
  fun parts(ms: Long) = max(1, ceil((ms - 500).coerceAtLeast(1) / PART_MS.toDouble()).toInt())

  /** [i] is the video after any edits. [edited] means it must be converted even if it would otherwise post as is. */
  fun plan(i: VideoInfo, maxShort: Int = 1080, maxFps: Double = 1000.0, edited: Boolean = false): Plan {
    val short = min(i.width, i.height).toDouble()
    val long = max(i.width, i.height).toDouble()
    // Quality is the short side, whatever the shape: 1080 × 2400 and 2400 × 1080 are both 1080p.
    val tier = when { short > 1440 -> 2160; short > 1080 -> 1440; else -> 1080 }
    val raw = maxShort == ORIGINAL
    // A phone that can't make 4K treats 4K as 2K, same as its quality chips show. Original still posts 4K as is.
    val cap = if (raw) 2160 else min(maxShort.coerceIn(720, 2160), makeTop)
    // Shrink so the short side matches the chosen quality. Both sides scale together, so the shape never changes.
    // Phone video encoders top out around 4096 pixels on the long side, so very long videos are kept under that.
    val scale = minOf(1.0, cap / short, MAX_LONG / long)
    val outW = even(i.width * scale); val outH = even(i.height * scale)
    val parts = parts(i.durationMs)
    val tooBig = scale < 0.999
    // Original keeps HEVC, which most phones record in. Anything else gets the format every phone plays.
    val codec = i.videoMime != MimeTypes.VIDEO_H264 && !(raw && i.videoMime == MimeTypes.VIDEO_H265)
    val audio = i.audioMime != null && i.audioMime != MimeTypes.AUDIO_AAC
    val fpsCut = !raw && i.fps > maxFps + 1
    // People watch while it downloads, so a 1080p file that's far heavier than it needs to be is made lighter.
    val heavy = !raw && min(outW, outH) <= 1080 && i.durationMs > 0 && i.size * 8000.0 / i.durationMs > rate(outW, outH, i.fps) * 1.5
    val convert = edited || tooBig || codec || audio || parts > 1 || fpsCut || heavy
    // A phone's video chip has a biggest size it can make, often 2K on budget phones. Asked for more, the phone
    // shrinks the video itself but keeps the data of the bigger size. So plan the biggest size it really makes.
    if (convert && !canMake(outW, outH)) {
      val lower = listOf(1440, 1080, 720).filter { it < min(outW, outH) }
      val fit = lower.firstOrNull { c -> val s = minOf(1.0, c / short, MAX_LONG / long); canMake(even(i.width * s), even(i.height * s)) } ?: lower.lastOrNull()
      if (fit != null) return plan(i, fit, if (raw) 1000.0 else maxFps, edited)
    }
    val note = when {
      !convert -> if (raw) L("Posts your exact file") else L("Posts as is · no compression")
      parts > 1 -> L("Long video · splits into {n} statuses", "n" to parts)
      tooBig -> L("Resizes to {res}p", "res" to min(outW, outH)) + " · " + if (fpsCut) "${fpsLabel(maxFps)} fps" else L("keeps {fps} fps", "fps" to fpsLabel(i.fps))
      fpsCut -> L("Converts to {fps} fps", "fps" to fpsLabel(maxFps))
      edited -> L("Edited · full quality")
      heavy && !codec && !audio -> L("Made lighter so it loads faster")
      else -> L("Converts to a format every phone plays")
    }
    return Plan(convert, outW, outH, parts, note, tier, if (fpsCut) maxFps else null)
  }

  /**
   * Bits per second for a converted video. Bigger and faster video needs more, but not in step: twice the frames
   * look alike, so they cost far less than twice the data. With [src] it also never spends much more than the
   * picked file has to give, so calm or already light videos stay light.
   */
  fun rate(w: Int, h: Int, fps: Double, src: VideoInfo? = null): Int {
    val px = w.toDouble() * h; val f = fps.coerceIn(24.0, 120.0)
    // 4K keeps the share it always had: whoever picks it wants the detail more than a light file.
    val want = if (min(w, h) > 1440) min(40e6, px * f * 0.11) else max(6e6, 8e6 * (px / FULL_HD).pow(0.75) * (f / 30).pow(0.32))
    if (src == null || src.durationMs <= 0 || src.width <= 0) return want.toInt()
    val has = src.size * 8000.0 / src.durationMs * (if (src.videoMime == MimeTypes.VIDEO_H264) 1.0 else 1.6)   // newer formats say more with less
    val share = min(1.0, px / (src.width.toDouble() * src.height)).pow(0.75) * min(1.0, f / src.fps.coerceIn(24.0, 120.0)).pow(0.32)
    return min(want, has * share * 1.3).coerceAtLeast(want * 0.5).toInt()
  }
  private const val FULL_HD = 1920.0 * 1080
  private const val STALL_MS = 60_000L

  /** This phone's H.264 video chips. Hardware ones only, unless it has none. Empty off a phone (tests). */
  private val makers by lazy {
    try {
      val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { c -> c.isEncoder && c.supportedTypes.any { it.equals(MimeTypes.VIDEO_H264, ignoreCase = true) } }
      val hardware = all.filter { if (Build.VERSION.SDK_INT >= 29) it.isHardwareAccelerated else !it.name.startsWith("OMX.google.") && !it.name.startsWith("c2.android.") }
      hardware.ifEmpty { all }.mapNotNull { runCatching { it.getCapabilitiesForType(MimeTypes.VIDEO_H264).videoCapabilities }.getOrNull() }
    } catch (_: Throwable) { emptyList() }
  }

  /** True if this phone can make a [w]×[h] video, either way round. */
  fun canMake(w: Int, h: Int) = makers.isEmpty() || makers.any { it.isSizeSupported(w, h) || it.isSizeSupported(h, w) }

  /** The biggest quality this phone can make: 2160, 1440, 1080 or 720 (short side of a normal phone video). */
  val makeTop by lazy { listOf(2160, 1440, 1080).firstOrNull { canMake(it * 16 / 9, it) } ?: 720 }

  /** Reads with the phone's video chip, and falls back to the slower built in reader for videos the chip can't open, like 4K on budget phones. */
  private fun readers(ctx: Context) = DefaultAssetLoaderFactory(ctx,
    DefaultDecoderFactory.Builder(ctx).setEnableDecoderFallback(true).build(), Clock.DEFAULT,
    DefaultMediaSourceFactory(ctx, DefaultExtractorsFactory().setMp4ExtractorFlags(Mp4Extractor.FLAG_READ_SEF_DATA)),
    DataSourceBitmapLoader(ctx))

  private fun even(v: Double) = (v / 2).roundToInt() * 2

  /** A frame from the video, scaled to fit in a box of [box]×[box] px. */
  fun frame(f: File, box: Int, atUs: Long = 1_000_000): Bitmap? = try {
    val r = MediaMetadataRetriever()
    try {
      r.setDataSource(f.path)
      val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) * 1000
      val t = min(atUs, dur / 2)
      if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, box, box)
      else r.getFrameAtTime(t)?.let { b ->
        val s = box.toFloat() / max(b.width, b.height)
        Bitmap.createScaledBitmap(b, (b.width * s).roundToInt(), (b.height * s).roundToInt(), true)
      }
    } finally { r.release() }
  } catch (_: Exception) { null }

  /** A still of the video as it looks after [e], taken where the kept part starts. */
  fun still(f: File, e: Edit, box: Int): Bitmap? = try {
    val b = if (e.startMs == 0L) frame(f, box) else {
      val r = MediaMetadataRetriever()
      try {
        r.setDataSource(f.path)
        if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(e.startMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST, box, box)
        else r.getFrameAtTime(e.startMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
      } finally { r.release() }
    }
    b?.let {
      val turned = if (e.turns == 0) it else Bitmap.createBitmap(it, 0, 0, it.width, it.height, android.graphics.Matrix().apply { postRotate(90f * e.turns) }, true)
      if (!e.cropped) turned else {
        val x = (e.l * turned.width).toInt(); val y = (e.t * turned.height).toInt()
        Bitmap.createBitmap(turned, x, y, ((e.r - e.l) * turned.width).toInt().coerceIn(1, turned.width - x), ((e.b - e.t) * turned.height).toInt().coerceIn(1, turned.height - y))
      }
    }
  } catch (_: Exception) { null }

  /** [n] small frames spread over the video, for the editor's film strip. */
  fun strip(f: File, n: Int): List<Bitmap> = try {
    val r = MediaMetadataRetriever()
    try {
      r.setDataSource(f.path)
      val us = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) * 1000
      (0 until n).mapNotNull { k ->
        val t = us * (2 * k + 1) / (2 * n)
        if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
        else r.getFrameAtTime(t)?.let { b -> val s = 160f / max(b.width, b.height); Bitmap.createScaledBitmap(b, (b.width * s).roundToInt(), (b.height * s).roundToInt(), true) }
      }
    } finally { r.release() }
  } catch (_: Exception) { emptyList() }

  fun saveJpeg(b: Bitmap, f: File, quality: Int) {
    f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }
  }

  /**
   * The free tier mark: "HD BY Lumi" reading down the right edge, vertically centred. The middle of the right edge
   * stays clear of the WhatsApp header, caption and Reply bar on both Android and iPhone.
   * Sized from the short side so it looks the same on any video.
   */
  private fun markEffect(ctx: Context, w: Int, h: Int): OverlayEffect {
    val short = min(w, h).toFloat()
    val shadow = android.graphics.Color.argb(130, 0, 0, 0)
    val lumi = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = ResourcesCompat.getFont(ctx, R.font.cormorant_italic)
      textSize = short * MARK_LUMI
      color = android.graphics.Color.argb(215, 255, 255, 255)
      setShadowLayer(short * 0.015f, 0f, short * 0.002f, shadow)
    }
    val hd = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = ResourcesCompat.getFont(ctx, R.font.jost)
      textSize = short * MARK_HD
      letterSpacing = 0.3f
      color = android.graphics.Color.argb(190, 255, 255, 255)
      setShadowLayer(short * 0.012f, 0f, short * 0.002f, shadow)
    }
    val pad = (short * 0.02f).roundToInt()
    val gap = short * 0.018f
    val fm = lumi.fontMetrics
    val hdW = hd.measureText("HD BY"); val lumiW = lumi.measureText("Lumi")
    val flat = Bitmap.createBitmap((hdW + gap + lumiW + pad * 2).roundToInt(), (fm.descent - fm.ascent + pad * 2).roundToInt(), Bitmap.Config.ARGB_8888)
    val base = pad - fm.ascent
    Canvas(flat).apply {
      drawText("HD BY", pad.toFloat(), base, hd)
      drawText("Lumi", pad + hdW + gap, base, lumi)
    }
    // Turn it a quarter clockwise so it reads top to bottom.
    val bmp = Bitmap.createBitmap(flat, 0, 0, flat.width, flat.height, android.graphics.Matrix().apply { postRotate(90f) }, true)
    val settings = StaticOverlaySettings.Builder()
      .setOverlayFrameAnchor(1f, 0f)
      .setBackgroundFrameAnchor(1f - 2f * (short * MARK_EDGE / w), 0f)
      .build()
    return OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(bmp, settings)))
  }

  /** Re-encodes with the phone's hardware encoder: H.264 + AAC, [w]×[h], original frame rate. */
  suspend fun transcode(
    ctx: Context, input: File, out: File, startMs: Long?, endMs: Long?, w: Int, h: Int, fps: Double, targetFps: Double? = null,
    mark: Boolean = false, edit: Edit = Edit(), onProgress: (Float) -> Unit,
  ) {
    val src = withContext(Dispatchers.IO) { try { probe(input) } catch (_: IOException) { null } }
    try { export(ctx, input, out, startMs, endMs, w, h, fps, targetFps, mark, edit, src, true, onProgress) }
    catch (e: IOException) {
      // Some phones can't run the sharper settings. The plain ones work everywhere.
      if (almostFull(ctx) || !input.exists()) throw e
      out.delete()
      export(ctx, input, out, startMs, endMs, w, h, fps, targetFps, mark, edit, src, false, onProgress)
    }
  }

  private suspend fun export(
    ctx: Context, input: File, out: File, startMs: Long?, endMs: Long?, w: Int, h: Int, fps: Double, targetFps: Double?,
    mark: Boolean, edit: Edit, src: VideoInfo?, best: Boolean, onProgress: (Float) -> Unit,
  ) = withContext(Dispatchers.Main) {
    val clip = MediaItem.Builder().setUri(Uri.fromFile(input))
    if (startMs != null && endMs != null) clip.setClippingConfiguration(
      MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(endMs).build()
    )
    val edited = EditedMediaItem.Builder(clip.build())
      .setRemoveAudio(edit.mute)
      .setEffects(Effects(emptyList(), listOfNotNull(
        targetFps?.let { FrameDropEffect.createDefaultFrameDropEffect(it.toFloat()) },
        // Turn first, then crop: the crop box is drawn on the turned picture. media3 turns anticlockwise.
        if (edit.turns != 0) androidx.media3.effect.ScaleAndRotateTransformation.Builder().setRotationDegrees(360f - 90f * edit.turns).build() else null,
        if (edit.cropped) androidx.media3.effect.Crop(edit.l * 2 - 1, edit.r * 2 - 1, 1 - edit.b * 2, 1 - edit.t * 2) else null,
        // Keeps fine detail when making a video smaller. The plain way skips pixels, which blurs and shimmers.
        if (best && src != null && src.with(edit).width > w * 1.05) LanczosResample.scaleToFit(w, h) else null,
        Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT),
        if (mark) markEffect(ctx, w, h) else null,
      )))
      .build()
    val bitrate = rate(w, h, targetFps ?: fps, src)
    val encoders = DefaultEncoderFactory.Builder(ctx)
      .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).apply {
        if (best) { setiFrameIntervalSeconds(2f); setEncoderPerformanceParameters(VideoEncoderSettings.RATE_UNSET, VideoEncoderSettings.RATE_UNSET) }
      }.build())
      .setEnableFallback(true)
      .build()
    val composition = Composition.Builder(EditedMediaItemSequence.Builder(edited).build())
      .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
      .build()
    val result = CompletableDeferred<Unit>()
    val transformer = Transformer.Builder(ctx)
      .setVideoMimeType(MimeTypes.VIDEO_H264)
      .setAudioMimeType(MimeTypes.AUDIO_AAC)
      .setAssetLoaderFactory(readers(ctx))
      .setEncoderFactory(encoders)
      .addListener(object : Transformer.Listener {
        override fun onCompleted(composition: Composition, exportResult: ExportResult) { result.complete(Unit) }
        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
          result.completeExceptionally(IOException(if (almostFull(ctx)) L(ALMOST_FULL) else L("Couldn't prepare the video ({code}).", "code" to exportException.errorCodeName)))
        }
      })
      .build()
    transformer.start(composition, out.path)
    try {
      val holder = ProgressHolder()
      // Some phones' video chips stop answering near the end and never finish. After a quiet minute give up, so
      // nobody waits forever; transcode then tries again with the plain settings.
      var last = -1 to -1L; var quietSince = System.currentTimeMillis()
      while (!result.isCompleted) {
        val pct = if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) holder.progress.also { onProgress(it / 100f) } else -1
        val now = pct to out.length()
        if (now != last) { last = now; quietSince = System.currentTimeMillis() }
        else if (System.currentTimeMillis() - quietSince > STALL_MS) {
          transformer.cancel(); throw IOException(L("Couldn't prepare the video ({code}).", "code" to "STUCK"))
        }
        delay(250)
      }
      result.await()
    } catch (e: CancellationException) { transformer.cancel(); throw e }
  }
}

fun fpsLabel(fps: Double): String {
  val common = listOf(24, 25, 30, 48, 50, 60, 90, 120, 144, 240)
  val near = common.minBy { kotlin.math.abs(it - fps) }
  // Phones record "60 fps" but drop frames in low light, so a clip can average 56. Within 8% counts as the common rate.
  return (if (kotlin.math.abs(near - fps) <= near * 0.08) near else fps.roundToInt()).toString()
}

fun qualityLabel(w: Int, h: Int, fps: Double) = "${min(w, h)}p · ${fpsLabel(fps)} fps"

fun people(n: Int) = if (n == 1) "1 person" else "$n people"
