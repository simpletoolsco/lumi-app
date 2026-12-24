package com.crisp.status

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What the user changed in the editor. Nothing touches the file: these are applied while converting.
 * [turns] is quarter turns clockwise. The crop box is 0..1 of the frame as it looks after turning.
 * [endMs] 0 means up to the end.
 */
data class Edit(
  val startMs: Long = 0, val endMs: Long = 0, val turns: Int = 0,
  val l: Float = 0f, val t: Float = 0f, val r: Float = 1f, val b: Float = 1f, val mute: Boolean = false,
) : java.io.Serializable {
  val cropped get() = l > 0.002f || t > 0.002f || r < 0.998f || b < 0.998f
  val none get() = startMs == 0L && endMs == 0L && turns == 0 && !cropped && !mute
  fun end(total: Long) = if (endMs in 1 until total) endMs else total
  /** One more quarter turn. The crop box turns with the picture. */
  fun turned() = copy(turns = (turns + 1) % 4, l = 1 - b, t = l, r = 1 - t, b = r)
}

/** The video as it will be after [e]: turned, cropped, trimmed and muted. */
fun VideoInfo.with(e: Edit): VideoInfo {
  if (e.none) return this
  val w = if (e.turns % 2 == 0) width else height
  val h = if (e.turns % 2 == 0) height else width
  return copy(width = (w * (e.r - e.l)).roundToInt(), height = (h * (e.b - e.t)).roundToInt(),
    durationMs = e.end(durationMs) - e.startMs, audioMime = if (e.mute) null else audioMime)
}

private const val MIN_CLIP_MS = 1_000L
private const val MIN_CROP = 0.2f

/** The biggest centred box of [ratio] (width / height in pixels) in a frame shaped [frame]. */
private fun Edit.cropTo(ratio: Float, frame: Float): Edit {
  val rel = ratio / frame                       // the same shape in 0..1 units
  val w = if (rel >= 1) 1f else rel
  val h = if (rel >= 1) 1 / rel else 1f
  return copy(l = (1 - w) / 2, t = (1 - h) / 2, r = (1 + w) / 2, b = (1 + h) / 2)
}

/** Moves one grabbed part of the crop box. [gx]/[gy]: -1 left/top, 1 right/bottom, 0 not held (both 0 moves the whole box). */
private fun Edit.dragCrop(gx: Int, gy: Int, dx: Float, dy: Float, rel: Float?): Edit {
  if ((gx == 0 && gy == 0) || (rel != null && (gx == 0 || gy == 0))) {   // a fixed shape only resizes from its corners
    val mx = dx.coerceIn(-l, 1 - r); val my = dy.coerceIn(-t, 1 - b)
    return copy(l = l + mx, r = r + mx, t = t + my, b = b + my)
  }
  if (rel == null) return copy(
    l = if (gx < 0) (l + dx).coerceIn(0f, r - MIN_CROP) else l,
    r = if (gx > 0) (r + dx).coerceIn(l + MIN_CROP, 1f) else r,
    t = if (gy < 0) (t + dy).coerceIn(0f, b - MIN_CROP) else t,
    b = if (gy > 0) (b + dy).coerceIn(t + MIN_CROP, 1f) else b,
  )
  // Fixed shape: the opposite corner stays put and the box grows or shrinks from it.
  val roomW = if (gx < 0) r else 1 - l
  val roomH = if (gy < 0) b else 1 - t
  val grow = if (abs(dx) > abs(dy)) dx * gx else dy * gy * rel
  val most = minOf(roomW, roomH * rel)
  val w = (r - l + grow).coerceIn(minOf(most, maxOf(MIN_CROP, MIN_CROP * rel)), most)
  val h = w / rel
  return copy(l = if (gx < 0) r - w else l, r = if (gx < 0) r else l + w, t = if (gy < 0) b - h else t, b = if (gy < 0) b else t + h)
}

private fun clock(ms: Long) = "%d:%02d.%d".format(ms / 60_000, ms / 1000 % 60, ms / 100 % 10)

@Composable
internal fun EditScreen(s: Studio, p: Picked) {
  val ctx = LocalContext.current
  val total = p.info.durationMs.coerceAtLeast(1)
  var e by rememberSaveable { mutableStateOf(p.edit) }
  var ratio by rememberSaveable { mutableStateOf<Float?>(null) }
  var playing by remember { mutableStateOf(false) }
  var at by remember { mutableLongStateOf(e.startMs) }
  BackHandler { s.closeEditor() }

  val player = remember {
    ExoPlayer.Builder(ctx).build().apply {
      setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(p.file)), e.startMs)
      repeatMode = Player.REPEAT_MODE_ONE
      prepare()
    }
  }
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
  DisposableEffect(player, lifecycle) {
    val l = object : Player.Listener { override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying } }
    val obs = androidx.lifecycle.LifecycleEventObserver { _, ev -> if (ev == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) player.pause() }
    player.addListener(l); lifecycle.addObserver(obs)
    onDispose { lifecycle.removeObserver(obs); player.removeListener(l); player.release() }
  }
  LaunchedEffect(e.mute) { player.volume = if (e.mute) 0f else 1f }
  // Follow the playhead, and loop inside the part that's kept.
  LaunchedEffect(playing) {
    while (playing) {
      val pos = player.currentPosition
      if (pos >= e.end(total) - 20 || pos < e.startMs - 250) player.seekTo(e.startMs)
      at = pos.coerceIn(e.startMs, e.end(total))
      delay(33)
    }
  }
  // While dragging, jump between key frames so it keeps up. On release, land on the exact frame.
  fun scrub(ms: Long) { player.pause(); player.setSeekParameters(SeekParameters.CLOSEST_SYNC); player.seekTo(ms); at = ms }
  fun settle() { player.setSeekParameters(SeekParameters.EXACT); player.seekTo(at.coerceAtMost((total - 50).coerceAtLeast(0))) }

  val frame = if (e.turns % 2 == 0) p.info.width.toFloat() / p.info.height else p.info.height.toFloat() / p.info.width

  Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
      RoundIcon(Icons.Rounded.Close, L("Cancel"), { s.closeEditor() })
      Spacer(Modifier.weight(1f))
      if (!e.none) Text(L("Reset"), color = Soft, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(CircleShape).clickable { e = Edit(); ratio = null; scrub(0); settle() }.padding(horizontal = 16.dp, vertical = 10.dp))
      Spacer(Modifier.width(6.dp))
      Text(L("Done"), color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape).background(Color.White).clickable { s.applyEdit(e) }.padding(horizontal = 22.dp, vertical = 11.dp))
    }

    // Side padding keeps the crop corners away from the edge, where Android's back swipe starts.
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 30.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
      val w = min(maxWidth, maxHeight * frame); val h = w / frame
      Box(Modifier.size(w, h), contentAlignment = Alignment.Center) {
        val odd = e.turns % 2 != 0
        androidx.compose.ui.viewinterop.AndroidView(
          { android.view.TextureView(it).also(player::setVideoTextureView) },
          Modifier.requiredSize(if (odd) h else w, if (odd) w else h).graphicsLayer { rotationZ = 90f * e.turns },
        )
        CropBox(e, onTap = {
          if (player.isPlaying) player.pause() else { if (at >= e.end(total) - 100) player.seekTo(e.startMs); player.play() }
        }) { gx, gy, dx, dy -> e = e.dragCrop(gx, gy, dx, dy, ratio?.let { it / frame }) }
        if (!playing) Box(Modifier.size(56.dp).clip(CircleShape).background(Ink.copy(0.45f)).border(1.dp, Color.White.copy(0.3f), CircleShape), contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
      }
    }

    val kept = e.end(total) - e.startMs
    val parts = Video.parts(kept)
    Text(clock(e.startMs) + "  –  " + clock(e.end(total)) + "  ·  " + L("{n}s", "n" to "%.1f".format(kept / 1000.0)), color = Color.White, fontSize = 13.sp,
      fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    Text(if (parts > 1) L("Long video · splits into {n} statuses", "n" to parts) else L("Drag the ends to trim and the corners to crop"),
      color = Faint, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp))
    Timeline(p, e, total, at,
      onStart = { ms -> val v = ms.coerceIn(0, (e.end(total) - MIN_CLIP_MS).coerceAtLeast(0)); e = e.copy(startMs = v); scrub(v) },
      onEnd = { ms -> val v = ms.coerceIn((e.startMs + MIN_CLIP_MS).coerceAtMost(total), total); e = e.copy(endMs = if (v >= total - 30) 0 else v); scrub(v) },
      onScrub = { ms -> scrub(ms.coerceIn(e.startMs, e.end(total))) },
      onDone = ::settle)

    Row(Modifier.fillMaxWidth().padding(top = 14.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      ShapeChip(L("Original"), ratio == null && !e.cropped) { ratio = null; e = e.copy(l = 0f, t = 0f, r = 1f, b = 1f) }
      listOf("9:16" to 9f / 16, "4:5" to 4f / 5, "1:1" to 1f, "16:9" to 16f / 9).forEach { (name, v) ->
        ShapeChip(name, ratio == v) { ratio = v; e = e.cropTo(v, frame) }
      }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Tool(painterResource(R.drawable.ic_rotate), L("Rotate"), false) { ratio = null; e = e.turned() }
      if (p.info.audioMime != null) Tool(painterResource(if (e.mute) R.drawable.ic_mute else R.drawable.ic_sound), if (e.mute) L("Muted") else L("Sound on"), e.mute) { e = e.copy(mute = !e.mute) }
    }
  }
}

@Composable
private fun ShapeChip(text: String, on: Boolean, onClick: () -> Unit) {
  Text(text, color = if (on) Ink else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
    modifier = Modifier.clip(CircleShape).background(if (on) Color.White else Color.White.copy(0.09f)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp))
}

@Composable
private fun RowScope.Tool(icon: Painter, text: String, on: Boolean, onClick: () -> Unit) {
  Row(Modifier.weight(1f).height(52.dp).glass(20.dp).background(if (on) Teal.copy(0.22f) else Color.Transparent).clickable(onClick = onClick),
    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
  }
}

/** The crop frame over the video: drag a corner, an edge or the inside. A tap plays or pauses. */
@Composable
private fun CropBox(e: Edit, onTap: () -> Unit, onDrag: (Int, Int, Float, Float) -> Unit) {
  val box by rememberUpdatedState(e)
  val tap by rememberUpdatedState(onTap)
  val drag by rememberUpdatedState(onDrag)
  Canvas(
    Modifier.fillMaxSize().systemGestureExclusion()
      .pointerInput(Unit) { detectTapGestures { tap() } }
      .pointerInput(Unit) {
        var gx = 0; var gy = 0
        detectDragGestures(onDragStart = { o ->
          val grab = 40.dp.toPx()
          fun side(v: Float, lo: Float, hi: Float) = when {
            abs(v - lo) > grab && abs(v - hi) > grab -> 0
            abs(v - lo) <= abs(v - hi) -> -1
            else -> 1
          }
          gx = side(o.x, box.l * size.width, box.r * size.width)
          gy = side(o.y, box.t * size.height, box.b * size.height)
        }) { c, d -> c.consume(); drag(gx, gy, d.x / size.width, d.y / size.height) }
      },
  ) {
    val a = Offset(e.l * size.width, e.t * size.height); val z = Offset(e.r * size.width, e.b * size.height)
    val dim = Color.Black.copy(0.6f)
    drawRect(dim, Offset.Zero, Size(size.width, a.y)); drawRect(dim, Offset(0f, z.y), Size(size.width, size.height - z.y))
    drawRect(dim, Offset(0f, a.y), Size(a.x, z.y - a.y)); drawRect(dim, Offset(z.x, a.y), Size(size.width - z.x, z.y - a.y))
    drawRect(Color.White.copy(0.55f), a, Size(z.x - a.x, z.y - a.y), style = Stroke(1.dp.toPx()))
    if (e.cropped) for (k in 1..2) {
      val x = a.x + (z.x - a.x) * k / 3; val y = a.y + (z.y - a.y) * k / 3
      drawLine(Color.White.copy(0.25f), Offset(x, a.y), Offset(x, z.y), 1.dp.toPx())
      drawLine(Color.White.copy(0.25f), Offset(a.x, y), Offset(z.x, y), 1.dp.toPx())
    }
    val arm = 20.dp.toPx(); val thick = 4.dp.toPx()
    for ((x, dx) in listOf(a.x to arm, z.x to -arm)) for ((y, dy) in listOf(a.y to arm, z.y to -arm)) {
      drawLine(Color.White, Offset(x, y), Offset(x + dx, y), thick, StrokeCap.Round)
      drawLine(Color.White, Offset(x, y), Offset(x, y + dy), thick, StrokeCap.Round)
    }
  }
}

/** Film strip with two ends to drag. Dragging anywhere else moves the playhead. */
@Composable
private fun Timeline(p: Picked, e: Edit, total: Long, at: Long, onStart: (Long) -> Unit, onEnd: (Long) -> Unit, onScrub: (Long) -> Unit, onDone: () -> Unit) {
  val strip by produceState<List<android.graphics.Bitmap>>(emptyList(), p.file) { value = withContext(Dispatchers.IO) { Video.strip(p.file, 10) } }
  val edit by rememberUpdatedState(e)
  val calls by rememberUpdatedState(Triple(onStart, onEnd, onScrub))
  val done by rememberUpdatedState(onDone)
  // The touch area is wider than the strip, so the outer half of each grip can be grabbed too.
  val side = 18.dp
  Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(58.dp)) {
    Row(Modifier.fillMaxSize().padding(horizontal = side, vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(0.08f))) {
      strip.forEach { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight()) }
    }
    Canvas(Modifier.fillMaxSize().systemGestureExclusion().pointerInput(total) {
      var held = 0
      val pad = side.toPx()
      fun ms(x: Float) = ((x - pad) / (size.width - pad * 2) * total).toLong().coerceIn(0, total)
      fun px(ms: Long) = pad + ms * (size.width - pad * 2) / total
      detectDragGestures(onDragStart = { o ->
        val a = px(edit.startMs); val z = px(edit.end(total))
        val grab = 32.dp.toPx()
        held = when {
          minOf(abs(o.x - a), abs(o.x - z)) > grab -> 0
          abs(o.x - a) <= abs(o.x - z) -> -1
          else -> 1
        }
      }, onDragEnd = { done() }, onDragCancel = { done() }) { c, _ ->
        c.consume()
        val v = ms(c.position.x)
        when (held) { -1 -> calls.first(v); 1 -> calls.second(v); else -> calls.third(v) }
      }
    }) {
      val pad = side.toPx(); val wide = size.width - pad * 2
      val a = pad + e.startMs * wide / total; val z = pad + e.end(total) * wide / total
      val dim = Ink.copy(0.72f); val edge = 3.dp.toPx(); val grip = 14.dp.toPx(); val round = CornerRadius(6.dp.toPx())
      drawRect(dim, Offset(pad, edge), Size(a - pad, size.height - edge * 2))
      drawRect(dim, Offset(z, edge), Size(pad + wide - z, size.height - edge * 2))
      drawRect(Color.White, Offset(a, 0f), Size(z - a, edge))
      drawRect(Color.White, Offset(a, size.height - edge), Size(z - a, edge))
      for (x in listOf(a, z)) {
        drawRoundRect(Color.White, Offset(x - grip / 2, 0f), Size(grip, size.height), round)
        drawLine(Ink.copy(0.5f), Offset(x, size.height * 0.35f), Offset(x, size.height * 0.65f), 2.dp.toPx(), StrokeCap.Round)
      }
      val h = pad + at.coerceIn(0, total) * wide / total
      if (h > a + grip && h < z - grip) drawLine(Color.White, Offset(h, edge), Offset(h, size.height - edge), 2.dp.toPx())
    }
  }
}
