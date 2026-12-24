@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.crisp.status

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.hypot
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import androidx.compose.ui.graphics.TileMode
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.PlayArrow

// ---------------- look ----------------
// Fonts ship inside the app (SIL Open Font License), so crisp looks the same on every phone.
// Jost for text, Cormorant Garamond Italic for the logo and big titles. Both are variable fonts.
private fun jost(w: Int) = Font(R.font.jost, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private val Body = FontFamily(jost(300), jost(400), jost(500), jost(600), jost(700))
private val Display = FontFamily(
  Font(R.font.cormorant_italic, FontWeight.Normal, FontStyle.Italic, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
  Font(R.font.cormorant_italic, FontWeight.Light, FontStyle.Italic, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
  Font(R.font.cormorant_italic, FontWeight.Medium, FontStyle.Italic, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)
private val Mono = FontFamily(Font(R.font.jetbrainsmono_medium, FontWeight.Medium), Font(R.font.jetbrainsmono_medium, FontWeight.Normal))
private val CrispType = Typography().let { t ->
  Typography(
    displayLarge = t.displayLarge.copy(fontFamily = Body), displayMedium = t.displayMedium.copy(fontFamily = Body),
    displaySmall = t.displaySmall.copy(fontFamily = Body), headlineLarge = t.headlineLarge.copy(fontFamily = Body),
    headlineMedium = t.headlineMedium.copy(fontFamily = Body), headlineSmall = t.headlineSmall.copy(fontFamily = Body),
    titleLarge = t.titleLarge.copy(fontFamily = Body), titleMedium = t.titleMedium.copy(fontFamily = Body),
    titleSmall = t.titleSmall.copy(fontFamily = Body), bodyLarge = t.bodyLarge.copy(fontFamily = Body),
    bodyMedium = t.bodyMedium.copy(fontFamily = Body), bodySmall = t.bodySmall.copy(fontFamily = Body),
    labelLarge = t.labelLarge.copy(fontFamily = Body), labelMedium = t.labelMedium.copy(fontFamily = Body),
    labelSmall = t.labelSmall.copy(fontFamily = Body),
  )
}
internal val Ink = Color(0xFF0A0A0F)
private val Violet = Color(0xFF7B61FF)
internal val Teal = Color(0xFF1FB59A)
internal val Soft = Color.White.copy(alpha = 0.62f)
internal val Faint = Color.White.copy(alpha = 0.40f)
private val Danger = Color(0xFFFF6B6B)

/** Frosted, softly lit panel with a bright top edge. */
fun Modifier.glass(radius: Dp = 28.dp, strength: Float = 1f) = this
  .clip(RoundedCornerShape(radius))
  .background(Brush.verticalGradient(listOf(Color.White.copy(0.11f * strength), Color.White.copy(0.04f * strength))))
  .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(0.24f), Color.White.copy(0.04f))), RoundedCornerShape(radius))

/** A tiny copy of [b]. Stretched back up it looks blurred, on every Android version. Halving step by step keeps it smooth. */
private fun softCopy(b: android.graphics.Bitmap): android.graphics.Bitmap {
  var out = b
  while (out.width > 40 && out.height > 40) out = android.graphics.Bitmap.createScaledBitmap(out, out.width / 2, out.height / 2, true)
  return out
}

@Composable
private fun Backdrop(image: android.graphics.Bitmap?) {
  Box(Modifier.fillMaxSize().background(Ink)) {
    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Violet.copy(0.30f), Color.Transparent), center = Offset(0f, 0f), radius = 1400f)))
    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Teal.copy(0.16f), Color.Transparent), center = Offset(1400f, 2600f), radius = 1500f)))
    Crossfade(image, animationSpec = tween(700), label = "backdrop") { b ->
      if (b != null) Image(
        b.asImageBitmap(), null, contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().alpha(0.55f).let { if (Build.VERSION.SDK_INT >= 31) it.blur(48.dp) else it.alpha(0.25f) },
      )
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Ink.copy(0.35f), Ink.copy(0.15f), Ink.copy(0.85f)))))
  }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true, busy: Boolean = false, modifier: Modifier = Modifier) {
  Box(
    modifier.fillMaxWidth().height(58.dp).clip(CircleShape)
      .background(if (enabled) Color.White else Color.White.copy(0.14f))
      .clickable(enabled = enabled && !busy, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Ink, strokeWidth = 2.dp)
    else Text(text, color = if (enabled) Ink else Faint, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
  }
}

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier) {
  Text(
    text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
    modifier = modifier.clip(CircleShape).background(Ink.copy(0.45f)).border(1.dp, Color.White.copy(0.14f), CircleShape)
      .padding(horizontal = 10.dp, vertical = 5.dp),
  )
}

@Composable
internal fun RoundIcon(icon: ImageVector, desc: String, onClick: () -> Unit, tint: Color = Color.White, modifier: Modifier = Modifier) {
  Box(modifier.size(44.dp).glass(22.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
    Icon(icon, desc, tint = tint, modifier = Modifier.size(20.dp))
  }
}

@Composable
private fun Wordmark(size: Int = 30) {
  Text("Lumi", color = Color.White, fontSize = (size * 1.35).sp, fontFamily = Display, fontStyle = FontStyle.Italic, letterSpacing = (size * 0.01).sp)
}

// ---------------- activity ----------------
class MainActivity : ComponentActivity() {
  private val studio get() = (application as CrispApp).studio

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    if (savedInstanceState == null) handle(intent)
    setContent {
      MaterialTheme(colorScheme = darkColorScheme(primary = Color.White, background = Ink, surface = Color(0xFF16161D)), typography = CrispType) {
        Root(studio)
      }
    }
  }

  override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

  override fun onResume() { super.onResume(); studio.onResume() }

  private fun handle(i: Intent?) {
    if (i?.action != Intent.ACTION_SEND) return
    val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
    uri?.let { studio.openTab("upload"); studio.pick(it) }
  }
}

@Composable
private fun Root(s: Studio) {
  val phase by s.phase.collectAsState()
  val picked by s.picked.collectAsState()
  val showPosts by s.showPosts.collectAsState()
  val showHelp by s.showHelp.collectAsState()
  val showLink by s.showLink.collectAsState()
  val showSettings by s.showSettings.collectAsState()
  val firstOpen = !Lang.chosen
  var intro by rememberSaveable { mutableStateOf(true) }   // the launch animation, once per start
  val introPro = false
  val editing = s.editing.collectAsState().value && phase == Phase.Home && picked != null
  val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
  Box(Modifier.fillMaxSize()) {
    Backdrop(if (!firstOpen && phase == Phase.Home && !showPosts && !showSettings) picked?.preview else null)
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
      val screen = when {
        !Lang.chosen -> "language"
        showHelp -> "help"
        showLink && phase == Phase.Home -> "Link"
        editing && !showPosts && !showSettings -> "edit"
        phase == Phase.Home && showPosts -> "posts"
        phase == Phase.Home && showSettings -> "settings"
        else -> phase.name
      }
      Box(Modifier.weight(1f).fillMaxWidth()) { Crossfade(screen, label = "screen") { key ->
        when (key) {
          "language" -> LanguageScreen(s, onBack = null)
          "Starting" -> Starting()
          "Link" -> LinkScreen(s)
          "Home" -> HomeScreen(s)
          "edit" -> picked?.let { EditScreen(s, it) }
          "posts" -> PostsScreen(s)
          "help" -> HelpScreen(s)
          "settings" -> SettingsScreen(s)
          else -> Broken(s)
        }
      } }
      if (!firstOpen && phase == Phase.Home && !showHelp && !showLink && !imeOpen && !editing) BottomNav(s)
    }
    if (intro) LaunchIntro(introPro) { intro = false }
  }
}

@Composable
private fun Starting() {
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    Wordmark(40)
    Spacer(Modifier.height(20.dp))
    CircularProgressIndicator(Modifier.size(20.dp), color = Soft, strokeWidth = 2.dp)
  }
}

@Composable
private fun Broken(s: Studio) {
  val msg by s.fatal.collectAsState()
  Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center) {
    Wordmark()
    Spacer(Modifier.height(16.dp))
    Text(L("Lumi couldn't start."), color = Color.White, fontSize = 18.sp)
    Text(msg ?: "", color = Soft, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(24.dp))
    PrimaryButton(L("Try again"), s::start)
  }
}

// ---------------- first open ----------------
/** Pick Lumi's language. On first open ([onBack] is null) it's saved with Continue; from Settings a tap saves it. */
@Composable
private fun LanguageScreen(s: Studio, onBack: (() -> Unit)?, onDone: () -> Unit = {}) {
  if (onBack != null) BackHandler { onBack() }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp)) {
    Box(Modifier.height(48.dp)) {
      if (onBack != null) RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, L("Back"), onBack)
    }
    if (onBack == null) Wordmark(44)
    Text(L("Choose your language"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp))
    if (onBack == null) Text(L("You can change it any time in Settings."), color = Soft, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(26.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Lang.options.forEach { (code, name) ->
        val on = Lang.code == code
        Row(
          Modifier.fillMaxWidth().glass(22.dp)
            .border(if (on) 1.5.dp else 0.dp, if (on) Color.White else Color.Transparent, RoundedCornerShape(22.dp))
            .clickable { s.setLanguage(code, save = onBack != null) }.padding(horizontal = 18.dp, vertical = 18.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
          if (on) Icon(Icons.Rounded.Check, null, tint = Teal, modifier = Modifier.size(20.dp))
        }
      }
    }
    if (onBack == null) {
      Spacer(Modifier.height(28.dp))
      PrimaryButton(L("Continue"), { s.setLanguage(Lang.code, save = true); onDone() })
    }
  }
}

// ---------------- link ----------------
/** Shown right before linking, the moment people worry about most. Every line here has to stay true in the code. */
@Composable
private fun TrustScreen(onContinue: () -> Unit, onLater: () -> Unit) {
  val ctx = LocalContext.current
  BackHandler(onBack = onLater)
  Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 32.dp, bottom = 12.dp)) {
    Wordmark(44)
    Text(L("Connect once with a code"), color = Color.White, fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 22.dp))
    Text(L("Lumi posts from your own number, so it needs to link to your account first."),
      color = Soft, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
    LinkedPicture()
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().glass(22.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
      TrustRow(Icons.Rounded.Lock, L("Your chats and videos never come to us"), L("Your contact list stays on this phone, only to know who can see your status."))
      TrustRow(Icons.Rounded.Check, L("Lumi only posts what you choose"), L("It doesn't save or show your chats."))
    }
    }
    // Outside the scrolling part, so nobody misses it however long the text above is.
    Text(L("Lumi isn't made by WhatsApp."),
      color = Soft, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 4.dp))
    PrimaryButton(L("Continue"), onContinue, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp))
    Text(L("Look around first"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 6.dp).align(Alignment.CenterHorizontally).clip(CircleShape).clickable(onClick = onLater).padding(horizontal = 18.dp, vertical = 10.dp))
    Text(L("Read the privacy policy"), color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 8.dp, bottom = 10.dp).align(Alignment.CenterHorizontally).clip(CircleShape).clickable { openLink(ctx, "$SITE/privacy/") }.padding(horizontal = 14.dp, vertical = 8.dp))
  }
}

/** A drawing of where Lumi shows up in WhatsApp and how to remove it. In Lumi's own look on purpose: it must not pass for WhatsApp's screen. */
@Composable
private fun LinkedPicture() {
  Column(Modifier.fillMaxWidth().glass(22.dp).border(1.dp, Teal.copy(0.55f), RoundedCornerShape(22.dp)).padding(16.dp)) {
    Text(L("In WhatsApp, under Linked devices"), color = Soft, fontSize = 12.sp)
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(38.dp).clip(CircleShape).background(Teal.copy(0.18f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_laptop), null, tint = Teal, modifier = Modifier.size(19.dp))
      }
      Spacer(Modifier.width(14.dp))
      Column(Modifier.weight(1f)) {
        Text("Chrome (Lumi)", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Text(L("Active now"), color = Soft, fontSize = 12.sp)
      }
      Text(L("Log out"), color = Danger, fontSize = 12.sp, modifier = Modifier.border(1.dp, Danger.copy(0.4f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp))
    }
    Text(L("Log out there to remove Lumi any time."), color = Soft, fontSize = 13.sp, lineHeight = 19.sp)
  }
}

@Composable
private fun TrustRow(icon: ImageVector, title: String, text: String) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
    Box(Modifier.size(34.dp).clip(CircleShape).background(Teal.copy(0.18f)), contentAlignment = Alignment.Center) {
      Icon(icon, null, tint = Teal, modifier = Modifier.size(17.dp))
    }
    Spacer(Modifier.width(14.dp))
    Column {
      Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
      Text(text, color = Soft, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 3.dp))
    }
  }
}

@Composable
private fun LinkScreen(s: Studio) {
  val code by s.pairingCode.collectAsState()
  val busy by s.linkBusy.collectAsState()
  val status by s.linkStatus.collectAsState()
  val error by s.linkError.collectAsState()
  var phone by rememberSaveable { mutableStateOf("") }

  // People see what linking does before they're asked for a number. A problem goes straight to the number screen, where it's shown.
  var ready by rememberSaveable { mutableStateOf(false) }
  if (!ready && code == null && !busy && error == null) { TrustScreen(onContinue = { ready = true }, onLater = s::linkLater); return }

  BackHandler { if (code != null) s.cancelLink() else ready = false }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp)) {
    Box(Modifier.height(48.dp)) {
      if (code != null) RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, L("Use a different number"), s::cancelLink)
      else if (!busy) RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, L("Back"), { ready = false })
    }
    Wordmark(44)
    Text(if (code == null) L("Link your own number") else L("Enter this code in your WhatsApp"), color = Color.White, fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(top = 22.dp))
    Text(if (code == null) L("Your status goes out from your number, like when you post it yourself. No bot number, and nobody in between.")
      else L("This code is from Lumi on your own phone. Never type in a code that someone else sends you."),
      color = Soft, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(26.dp))

    Column(Modifier.fillMaxWidth().glass().padding(20.dp)) {
      if (code == null) {
        Text(L("The number you post your statuses with"), color = Soft, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Row(
          Modifier.fillMaxWidth().height(56.dp).glass(18.dp, 0.8f).padding(horizontal = 16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("+", color = Soft, fontSize = 18.sp)
          Spacer(Modifier.width(6.dp))
          BasicTextField(
            phone, { v -> phone = v.filter(Char::isDigit).take(15) },
            singleLine = true, enabled = !busy,
            textStyle = TextStyle(fontFamily = Body, color = Color.White, fontSize = 18.sp, letterSpacing = 1.sp),
            cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
              if (phone.isEmpty()) Text(L("Country code and number"), color = Faint, fontSize = 18.sp, maxLines = 1)
              inner()
            },
          )
        }
        Text(L("Country code first, no spaces needed."), color = Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
        Text(L("Just got this number? Use WhatsApp normally for a while before linking it."), color = Faint, fontSize = 12.sp, lineHeight = 17.sp,
          modifier = Modifier.padding(top = 4.dp, start = 4.dp))
        Spacer(Modifier.height(18.dp))
        PrimaryButton(L("Get pairing code"), { s.link(phone) }, enabled = phone.length >= 8, busy = busy)
        Text(L("HOW IT WORKS"), color = Faint, fontSize = 11.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(top = 28.dp, bottom = 6.dp))
        Steps(
          L("Enter your number and get a pairing code"),
          L("Type the code into WhatsApp on this phone"),
          L("Lumi shows up in Linked devices"),
        )
      } else {
        val clipCtx = androidx.compose.ui.platform.LocalContext.current
        var copied by remember(code) { mutableStateOf(false) }
        LaunchedEffect(copied) { if (copied) { delay(2000); copied = false } }
        Text(L("Your pairing code"), color = Soft, fontSize = 13.sp)
        Column(
          Modifier.fillMaxWidth().padding(vertical = 12.dp).clip(RoundedCornerShape(20.dp))
            .clickable {
              val clip = android.content.ClipData.newPlainText(L("Pairing code"), code!!.replace("-", ""))
              if (android.os.Build.VERSION.SDK_INT >= 33)
                clip.description.extras = android.os.PersistableBundle().apply { putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true) }
              (clipCtx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip)
              copied = true
            }
            .padding(vertical = 8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(code!!, color = Color.White, fontSize = 34.sp, fontFamily = Mono,
            letterSpacing = 4.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            if (copied) Icon(Icons.Rounded.Check, null, tint = Teal, modifier = Modifier.size(14.dp))
            else Icon(painterResource(R.drawable.ic_copy), null, tint = Soft, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (copied) L("Copied") else L("Tap to copy"), color = if (copied) Teal else Soft, fontSize = 12.sp)
          }
        }
        Steps(
          L("Open WhatsApp → Settings → Linked devices"),
          L("Tap Link a device, then Link with phone number instead"),
          L("Type this code"),
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          CircularProgressIndicator(Modifier.size(14.dp), color = Soft, strokeWidth = 1.5.dp)
          Spacer(Modifier.width(10.dp))
          Text(status ?: L("Waiting for you to enter the code…"), color = Soft, fontSize = 13.sp)
        }
        if (status == null) Text(
          L("Wrong number? Use a different one"), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(top = 14.dp).clip(CircleShape).clickable(onClick = s::cancelLink).padding(vertical = 6.dp),
        )
      }
      error?.let { Text(it, color = Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp)) }
    }

    Spacer(Modifier.weight(1f).heightIn(min = 32.dp))
    Text(L("Lumi isn't made by WhatsApp."),
      color = Faint, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 32.dp, start = 8.dp, end = 8.dp))
    Text(L("Privacy and help"), color = Soft, fontSize = 12.sp,
      modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally).clip(CircleShape).clickable { s.showHelp.value = true }.padding(horizontal = 8.dp, vertical = 4.dp))
  }
}

@Composable
private fun Steps(vararg steps: String) {
  steps.forEachIndexed { i, t ->
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
      Text("${i + 1}", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.size(20.dp).clip(CircleShape).background(Color.White.copy(0.85f)).padding(top = 2.dp))
      Spacer(Modifier.width(12.dp))
      Text(t, color = Color.White.copy(0.85f), fontSize = 14.sp, lineHeight = 20.sp)
    }
  }
}

// ---------------- home / post ----------------
@Composable
private fun HomeScreen(s: Studio) {
  val ctx = LocalContext.current
  val picked by s.picked.collectAsState()
  val picking by s.picking.collectAsState()
  val progress by s.progress.collectAsState()
  val posts by s.posts.collectAsState()
  val notice by s.notice.collectAsState()
  val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(s::pick) }
  val pick = { pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }

  val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
      notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
  }
  BackHandler(enabled = picked != null && progress?.running != true) { s.clearPick() }

  Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
      Wordmark(36)
      Spacer(Modifier.weight(1f))
      Box(Modifier.size(44.dp).glass(22.dp).clickable { s.showHelp.value = true }, contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_help), L("Help and privacy"), tint = Color.White.copy(0.8f), modifier = Modifier.size(22.dp))
      }
    }
    UpdatePill(s)
    Box(Modifier.fillMaxWidth().padding(bottom = 14.dp).height(1.dp).background(Color.White.copy(0.08f)))

    val p = progress
    when {
      p != null && (p.running || p.error != null || (p.done && picked == null)) ->
        ProgressPanel(p, onDone = s::dismissProgress, onRetry = { s.dismissProgress(); s.post(s.lastChat) }, canRetry = picked != null, onOpenChat = s::openMyChat,
          onCancel = s::cancelPost, cancelling = s.cancelling.collectAsState().value)
      picked == null -> EmptyPicker(picking, pick, true)
      else -> Composer(s, picked!!, pick)
    }
    // With a video picked the editor fills the screen, so it shows the message itself, above Post.
    val composing = picked != null && !(p != null && (p.running || p.error != null))
    if (!composing) notice?.let {
      Text(it, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp).fillMaxWidth().glass(16.dp).padding(14.dp))
    }
  }
}

@Composable
private fun EmptyPicker(busy: Boolean, pick: () -> Unit, pro: Boolean) {
  Box(Modifier.fillMaxSize().padding(bottom = 24.dp), contentAlignment = Alignment.Center) {
    Column(
      Modifier.fillMaxWidth().aspectRatio(0.78f).glass(36.dp).clickable(enabled = !busy, onClick = pick).padding(28.dp),
      verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(Modifier.size(76.dp).clip(CircleShape).background(Color.White.copy(0.95f)), contentAlignment = Alignment.Center) {
        if (busy) CircularProgressIndicator(Modifier.size(26.dp), color = Ink, strokeWidth = 2.dp)
        else Icon(Icons.Rounded.Add, L("Choose a video"), tint = Ink, modifier = Modifier.size(34.dp))
      }
      Spacer(Modifier.height(22.dp))
      Text(if (busy) L("Opening video…") else L("Choose a video"), color = Color.White, fontSize = 30.sp, fontFamily = Display, fontStyle = FontStyle.Italic)
      Spacer(Modifier.height(8.dp))
      Text(if (pro) L("Full quality, no blur\nUp to 4K at any frame rate") else L("Full quality, no blur\n720p free · up to 4K with Pro"), color = Soft, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
    }
    Text(L("Tip: share videos to Lumi straight from your gallery"), color = Faint, fontSize = 12.sp, textAlign = TextAlign.Center,
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
  }
}

@Composable
private fun Composer(s: Studio, p: Picked, pick: () -> Unit) {
  var deleteTip by remember { mutableStateOf(false) }
  // The other way to post: the video goes to the user's own chat and they forward it to their status.
  var chatTip by remember { mutableStateOf(false) }
  if (chatTip) AlertDialog(
    onDismissRequest = { chatTip = false },
    title = { Text(L("Send to your chat?")) },
    text = { Text(L("Lumi sends the video to your Message yourself chat in WhatsApp, in the quality you picked. Then you post it yourself: hold the video, tap Forward and pick My status.\n\nWhatsApp asks who can see it, and you delete it in WhatsApp like any status.")) },
    confirmButton = { TextButton({ chatTip = false; s.markChatTip(); s.post(toChat = true) }) { Text(L("Send")) } },
    dismissButton = { TextButton({ chatTip = false }) { Text(L("Cancel")) } },
    containerColor = Color(0xFF17171F), shape = RoundedCornerShape(28.dp),
  )
  if (deleteTip) AlertDialog(
    onDismissRequest = { deleteTip = false },
    title = { Text(L("Before you post")) },
    text = { Text(L("To remove a Lumi status later, delete it in Your posts here in Lumi. Deleting it in WhatsApp only takes it off your phone, and people can still see it.\n\nYou can read this again in Help.")) },
    confirmButton = { TextButton({ deleteTip = false; s.markDeleteTip(); s.post() }) { Text(L("Got it, post")) } },
    dismissButton = { TextButton({ deleteTip = false }) { Text(L("Cancel")) } },
    containerColor = Color(0xFF17171F), shape = RoundedCornerShape(28.dp),
  )
  // Many phones stutter on 4K, so a 4K post asks once more before it goes out.
  var ask4k by remember { mutableStateOf(false) }
  val goes4k = (if (p.plan.convert) minOf(p.plan.outW, p.plan.outH) else minOf(p.out.width, p.out.height)) > 1440
  if (ask4k) AlertDialog(
    onDismissRequest = { ask4k = false },
    title = { Text(L("Post in 4K?")) },
    text = { Text(L("Many phones can't play 4K smoothly. 2K looks almost the same and plays on more phones.")) },
    confirmButton = { TextButton({ ask4k = false; if (!s.deleteTipSeen) deleteTip = true else s.post() }) { Text(L("Post in 4K")) } },
    dismissButton = { TextButton({ ask4k = false; s.setQuality(1440) }) { Text(L("Switch to 2K")) } },
    containerColor = Color(0xFF17171F), shape = RoundedCornerShape(28.dp),
  )
  // Budget chips fall behind on 2K at 120 fps (seen on the CAMON), so that asks once more too.
  var ask120 by remember { mutableStateOf(false) }
  val outShort = if (p.plan.convert) minOf(p.plan.outW, p.plan.outH) else minOf(p.out.width, p.out.height)
  val goes2k120 = outShort in 1081..1440 && (p.plan.outFps ?: p.info.fps) >= 110
  if (ask120) AlertDialog(
    onDismissRequest = { ask120 = false },
    title = { Text(L("Post 2K at 120 fps?")) },
    text = { Text(L("Some phones can't play 2K at 120 fps smoothly. 90 fps looks almost as smooth and plays on more phones.")) },
    confirmButton = { TextButton({ ask120 = false; if (!s.deleteTipSeen) deleteTip = true else s.post() }) { Text(L("Post at 120 fps")) } },
    dismissButton = { TextButton({ ask120 = false; s.setQuality(1440); s.setFps(90) }) { Text(L("Switch to 90 fps")) } },
    containerColor = Color(0xFF17171F), shape = RoundedCornerShape(28.dp),
  )
  val caption by s.caption.collectAsState()
  val aud by s.audience.collectAsState()
  val linked by s.linked.collectAsState()
  val picking by s.picking.collectAsState()
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // preview
    Box(Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(30.dp)).border(1.dp, Color.White.copy(0.16f), RoundedCornerShape(30.dp))) {
      p.preview?.let { bmp ->
        // Soft, dimmed fill behind, and the whole frame on top so the preview matches the posted video, mark included.
        // The fill is blurred so it never reads as a second video.
        val soft = remember(bmp) { softCopy(bmp) }
        Image(soft.asImageBitmap(), null, contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().let { if (Build.VERSION.SDK_INT >= 31) it.blur(24.dp) else it })
        Box(Modifier.fillMaxSize().background(Ink.copy(0.6f)))
        Box(Modifier.align(Alignment.Center).aspectRatio(p.out.width.toFloat() / p.out.height)) {
          // Every pick is saved under the same file name, so key on the pick itself: a new video gets a fresh player and view.
          // Plays the converted sample when there is one (its mark is already drawn in), else the original.
          val sample by s.sample.collectAsState()
          val making by s.sampleBusy.collectAsState()
          androidx.compose.runtime.key(bmp, sample) { 
            // An edited video only plays once its preview is made, because the file itself is still the original.
            if (sample != null || p.edit.none) PreviewVideo(sample ?: p.file, bmp, p.plan.mark && sample == null)
            else { Image(bmp.asImageBitmap(), null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
          }
          if (making || sample != null) Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 58.dp).clip(CircleShape).background(Ink.copy(0.6f)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (making) { CircularProgressIndicator(Modifier.size(12.dp), color = Soft, strokeWidth = 1.5.dp); Spacer(Modifier.width(6.dp)) }
            Text(if (making) L("Making preview…") else L("Preview · first {n}s at your settings", "n" to SAMPLE_MS / 1000), color = Soft, fontSize = 11.sp)
          }
        }
      }
      Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Ink.copy(0.7f)))))
      RoundIcon(Icons.Rounded.Close, L("Remove video"), s::clearPick, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp))
      Row(Modifier.align(Alignment.BottomStart).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Pill(qualityLabel(p.out.width, p.out.height, p.info.fps))
        Pill(DateUtils.formatElapsedTime(p.out.durationMs / 1000))
        if (p.edit.none) Pill(L("%.1f MB").format(p.info.size / 1e6))
      }
      Row(Modifier.align(Alignment.TopStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(L("Change") to pick, L("Edit") to s::openEditor).forEach { (name, go) ->
          Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.height(44.dp).glass(22.dp).background(Ink.copy(0.35f)).clickable(onClick = { go() }).padding(horizontal = 18.dp, vertical = 12.dp))
        }
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
      Box(Modifier.size(6.dp).clip(CircleShape).background(if (p.plan.convert) Color(0xFFFFC857) else Teal))
      Spacer(Modifier.width(8.dp))
      Text(p.plan.note, color = Soft, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
    }
    FormatChoice(s, p.out, p.plan)

    // caption
    Box(Modifier.fillMaxWidth().glass(22.dp).padding(horizontal = 18.dp, vertical = 16.dp)) {
      BasicTextField(
        caption, { s.caption.value = it.take(700) },
        textStyle = TextStyle(fontFamily = Body, color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Color.White),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner -> if (caption.isEmpty()) Text(L("Add a caption"), color = Faint, fontSize = 15.sp); inner() },
      )
    }

    // Who sees the status is WhatsApp's own privacy setting, so Lumi doesn't show it. It only
    // speaks up if it couldn't read that setting, or if it lets nobody see the status.
    val ready = aud as? Aud.Ready
    (aud as? Aud.Failed)?.takeIf { linked }?.let { Text(it.message, color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
    s.notice.collectAsState().value?.let { Text(it, color = Color.White, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().glass(16.dp).padding(14.dp)) }
    PrimaryButton(
      text = when {
        picking -> L("Opening video…")
        !linked -> L("Link your account to post")
        aud is Aud.Failed -> L("Try again")
        ready == null -> L("Getting ready…")
        ready.count == 0 -> L("Your status privacy lets nobody see it")
        else -> L("Post status")
      },
      onClick = { when { !linked -> s.askLink(); aud is Aud.Failed -> s.refreshAudience(); goes4k -> ask4k = true; goes2k120 -> ask120 = true; !s.deleteTipSeen -> deleteTip = true; else -> s.post() } },
      enabled = !picking && (!linked || aud is Aud.Failed || (ready != null && ready.count > 0)),
      modifier = Modifier.padding(top = 4.dp),
    )
    if (linked) TextButton(
      { if (!s.chatTipSeen) chatTip = true else s.post(toChat = true) },
      enabled = !picking, modifier = Modifier.align(Alignment.CenterHorizontally),
    ) { Text(L("Send to my chat instead"), color = Soft, fontSize = 14.sp) }
  }
}

@Composable
private fun ProgressPanel(p: Progress, onDone: () -> Unit, onRetry: () -> Unit, canRetry: Boolean, onCancel: () -> Unit = {}, cancelling: Boolean = false, onOpenChat: () -> Unit = {}) {
  Box(Modifier.fillMaxSize().padding(bottom = 24.dp), contentAlignment = Alignment.Center) {
    Column(Modifier.fillMaxWidth().glass(36.dp).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        when {
          p.done -> Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, null, tint = Ink, modifier = Modifier.size(36.dp))
          }
          p.error != null -> Box(Modifier.size(72.dp).clip(CircleShape).background(Danger.copy(0.2f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Warning, null, tint = Danger, modifier = Modifier.size(32.dp))
          }
          else -> CircularProgressIndicator(Modifier.size(64.dp), color = Color.White, trackColor = Color.White.copy(0.1f), strokeWidth = 3.dp)
        }
      }
      Spacer(Modifier.height(20.dp))
      Text(p.text, color = Color.White, fontSize = 30.sp, fontFamily = Display, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center)
      if (p.running) {
        val f = p.fraction
        Spacer(Modifier.height(16.dp))
        if (f != null) {
          val anim by animateFloatAsState(f, label = "progress")
          LinearProgressIndicator({ anim }, Modifier.fillMaxWidth().height(4.dp).clip(CircleShape), color = Color.White, trackColor = Color.White.copy(0.12f))
          Text("${(f * 100).roundToInt()}%", color = Soft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        } else LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape), color = Color.White, trackColor = Color.White.copy(0.12f))
        Text(L("You can leave the app. It keeps going."), color = Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
        // Gone while a part is being sent: by then it's going out and can't be stopped.
        if (!p.sending) TextButton(onCancel, enabled = !cancelling, modifier = Modifier.padding(top = 10.dp)) {
          Text(if (cancelling) L("Cancelling…") else L("Cancel"), color = if (cancelling) Faint else Soft)
        }
      }
      p.error?.let { Text(it, color = Soft, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)) }
      if (p.done && p.chat) {
        Text(L("Open Message yourself in WhatsApp, hold the video, tap Forward and pick My status."),
          color = Soft, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(24.dp)); PrimaryButton(L("Open WhatsApp"), { onOpenChat(); onDone() })
        TextButton(onDone, Modifier.padding(top = 6.dp)) { Text(L("Done"), color = Soft) }
      } else if (p.done) {
        Text(L("Full quality, exactly as you picked it."), color = Soft, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(24.dp)); PrimaryButton(L("Done"), onDone)
      }
      if (p.error != null) {
        Spacer(Modifier.height(24.dp))
        if (canRetry) PrimaryButton(L("Try again"), onRetry)
        TextButton(onDone, Modifier.padding(top = 6.dp)) { Text(L("Close"), color = Soft) }
      }
    }
  }
}

// ---------------- your posts ----------------
@Composable
private fun PostsScreen(s: Studio) {
  val posts by s.posts.collectAsState()
  val deleting by s.deleting.collectAsState()
  val notice by s.notice.collectAsState()
  var confirm by remember { mutableStateOf<PostItem?>(null) }
  BackHandler { s.showPosts.value = false }

  Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(L("Your posts"), color = Color.White, fontSize = 32.sp, fontFamily = Display, fontStyle = FontStyle.Italic)
    }
    Text(L("Statuses posted with Lumi in the last 24 hours. Delete them here to remove them for everyone. Deleting in WhatsApp only takes them off your phone."),
      color = Soft, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
    notice?.let { Text(it, color = Danger, fontSize = 13.sp, modifier = Modifier.padding(4.dp)) }
    Spacer(Modifier.height(10.dp))
    if (posts.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
      Text(L("Nothing live right now"), color = Faint, fontSize = 15.sp)
    } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      items(posts, key = { it.id }) { item -> PostRow(item, deleting == item.id) { confirm = item } }
    }
    Spacer(Modifier.height(16.dp))
  }

  confirm?.let { item ->
    AlertDialog(
      onDismissRequest = { confirm = null },
      title = { Text(L("Delete for everyone?")) },
      text = { Text(L("This status disappears for everyone who can see it.")) },
      confirmButton = { TextButton({ s.delete(item); confirm = null }) { Text(L("Delete"), color = Danger) } },
      dismissButton = { TextButton({ confirm = null }) { Text(L("Keep")) } },
      containerColor = Color(0xFF17171F), shape = RoundedCornerShape(28.dp),
    )
  }
}

@Composable
private fun PostRow(p: PostItem, busy: Boolean, onDelete: () -> Unit) {
  val thumb = remember(p.thumb) { p.thumb?.let { BitmapFactory.decodeFile(it) } }
  Row(Modifier.fillMaxWidth().glass(22.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(48.dp).height(66.dp).clip(RoundedCornerShape(12.dp)).background(Violet.copy(0.25f))) {
      thumb?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
      Text(DateUtils.getRelativeTimeSpanString(p.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
      Text("${if (p.emoji.isNotEmpty()) p.emoji + " " else ""}${L(p.title)}", color = Soft, fontSize = 13.sp)
      if (p.width > 0) Text(qualityLabel(p.width, p.height, p.fps), color = Faint, fontSize = 12.sp)
    }
    if (busy) CircularProgressIndicator(Modifier.size(20.dp).offset(x = (-12).dp), color = Soft, strokeWidth = 2.dp)
    else Icon(Icons.Rounded.Delete, L("Delete for everyone"), tint = Danger,
      modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onDelete).padding(11.dp))
  }
}

// ---------------- quality ----------------
/** Two rows, resolution and frame rate. Everything is shown; what the video doesn't have is greyed. */
@Composable
private fun FormatChoice(s: Studio, info: VideoInfo, plan: Plan) {
  val chosenRes by s.quality.collectAsState()
  val chosenFps by s.proFps.collectAsState()
  val short = minOf(info.width, info.height)
  val top = when { short > 1440 -> 2160; short > 1080 -> 1440; short > 720 -> 1080; else -> 720 }
  // Every option is shown. Ones above what the video has are greyed and only explain why.
  val resOptions = listOf(720 to "720p", 1080 to "1080p", 1440 to "2K", 2160 to "4K", ORIGINAL to L("Original"))
  val fpsOptions = listOf(30, 60, 90, 120).map { it to it.toString() } +
    if (info.fps > 121) listOf(1000 to fpsLabel(info.fps)) else emptyList()
  val phoneTop = Video.makeTop                          // budget phones can't make 4K, Original still posts it as is
  val resOk = { q: Int -> (q <= top && q <= phoneTop) || q == ORIGINAL }
  val fpsOk = { cap: Int -> cap == 30 || info.fps >= cap * 0.9 }   // a "60 fps" clip that dipped to 56 in low light still counts
  val srcRes = mapOf(720 to "720p", 1080 to "1080p", 1440 to "2K", 2160 to "4K")[top]
  var why by remember(info) { mutableStateOf<String?>(null) }
  val res = resOptions.filter { resOk(it.first) }.last { it.first <= chosenRes.coerceAtLeast(720) }.first
  val fps = fpsOptions.filter { fpsOk(it.first) }.last { it.first <= chosenFps }.first
  val raw = res == ORIGINAL                                        // keeps the video's own frame rate
  val ownFps = fpsOptions.last { fpsOk(it.first) }.first
  val is4k = (res == 2160 || (raw && short > 1440))
  val is120 = (if (raw) ownFps else fps) >= 120                   // budget chips fall behind on 2K 120 (seen on the CAMON)
  val warn = is4k || (is120 && !(raw && plan.convert))

  Column(Modifier.fillMaxWidth().glass(22.dp).padding(6.dp)) {
    ChoiceLabel(L("RESOLUTION"))
    Row(Modifier.fillMaxWidth()) {
      resOptions.forEach { (q, label) ->
        val ok = resOk(q)
        Chip(label, ok && res == q, locked = false, greyed = !ok,
          onClick = { if (ok) { why = null; s.setQuality(q) } else why = if (q > top) L("Your video is {res}, so it can't go higher.", "res" to srcRes)
            else L("Your phone can make videos up to {res}. Original posts your file without changing it.", "res" to (mapOf(720 to "720p", 1080 to "1080p", 1440 to "2K")[phoneTop] ?: "4K")) })
      }
    }
    ChoiceLabel(L("FRAME RATE"))
    Row(Modifier.fillMaxWidth()) {
      fpsOptions.forEach { (cap, label) ->
        val ok = if (raw) cap == ownFps else fpsOk(cap)
        Chip(label, ok && (raw || fps == cap), locked = false, greyed = !ok,
          onClick = { if (raw) why = L("Original keeps your video's own frame rate.") else if (ok) { why = null; s.setFps(cap) } else why = L("Your video is {fps} fps, so it can't go higher.", "fps" to fpsLabel(info.fps)) })
      }
    }
    Text(
      why ?: when {
        is4k -> L("Many phones can't play 4K smoothly. 2K looks almost the same and plays on more phones.")
        raw && plan.convert -> L("This one has to be converted, so it won't be your exact file.")
        is120 -> L("Some phones can't play 120 fps smoothly. 60 or 90 plays smoother on more phones.")
        raw -> L("Your exact file, with nothing changed.")
        fps >= 90 -> L("Extra smooth. Looks best on phones with a fast screen.")
        res == 1440 -> L("Sharper than 1080p and lighter than 4K. Plays well on most phones.")
        else -> L("Loads fast and plays smoothly on most phones.")
      },
      color = if (warn && why == null) Color(0xFFFFC857) else Faint, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
    )
  }
}

@Composable
private fun ChoiceLabel(text: String) =
  Text(text, color = Faint, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium,
    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 6.dp))

@Composable
private fun RowScope.Chip(label: String, selected: Boolean, locked: Boolean, onClick: () -> Unit, greyed: Boolean = false) {
  Row(
    Modifier.weight(1f).height(40.dp).clip(CircleShape).background(if (selected) Color.White else Color.Transparent).clickable(onClick = onClick),
    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, color = when { selected -> Ink; greyed -> Color.White.copy(0.22f); else -> Soft }, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    if (locked) {
      Spacer(Modifier.width(4.dp))
      Icon(Icons.Rounded.Lock, null, tint = Faint, modifier = Modifier.size(12.dp))
    }
  }
}

@Composable
private fun PreviewVideo(file: java.io.File, still: android.graphics.Bitmap, mark: Boolean) {
  val ctx = LocalContext.current
  var playing by remember(file) { mutableStateOf(false) }
  var drawn by remember(file) { mutableStateOf(false) }
  val player = remember(file) {
    androidx.media3.exoplayer.ExoPlayer.Builder(ctx).build().apply {
      setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(file)))
      repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE
      prepare()
    }
  }
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
  DisposableEffect(player, lifecycle) {
    val l = object : androidx.media3.common.Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
      override fun onRenderedFirstFrame() { drawn = true }
    }
    val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) player.pause() }
    player.addListener(l); lifecycle.addObserver(obs)
    onDispose { lifecycle.removeObserver(obs); player.removeListener(l); player.release() }
  }
  Box(Modifier.fillMaxSize().clickable { if (player.isPlaying) player.pause() else player.play() }) {
    androidx.compose.ui.viewinterop.AndroidView({ android.view.TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize())
    if (!drawn) Image(still.asImageBitmap(), null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
    if (!playing) Box(Modifier.align(Alignment.Center).size(56.dp).clip(CircleShape).background(Ink.copy(0.45f)).border(1.dp, Color.White.copy(0.3f), CircleShape),
      contentAlignment = Alignment.Center) {
      Icon(Icons.Rounded.PlayArrow, L("Play preview"), tint = Color.White, modifier = Modifier.size(30.dp))
    }
  }
}

// ---------------- updates ----------------
private val Blue = Color(0xFF2F80FF)

@Composable
private fun UpdatePill(s: Studio) {
  val u by s.update.collectAsState()
  val prog by s.updateProgress.collectAsState()
  val err by s.updateError.collectAsState()
  var open by remember { mutableStateOf(false) }
  val up = u ?: return
  Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 14.dp), horizontalArrangement = Arrangement.End) {
    Row(
      Modifier.height(40.dp).shadow(18.dp, CircleShape, ambientColor = Blue, spotColor = Blue).clip(CircleShape).background(Blue)
        .clickable { open = true }.padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(prog?.let { L("Updating {n}%", "n" to (it * 100).toInt()) } ?: L("Update"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
      Spacer(Modifier.width(6.dp))
      Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(16.dp))
    }
  }
  if (open) AlertDialog(
    onDismissRequest = { open = false },
    title = { Text(L("Lumi {v} is ready", "v" to up.versionName)) },
    text = {
      Column {
        if (up.notes.isNotBlank()) Text(up.notes, color = Soft, fontSize = 14.sp, lineHeight = 20.sp)
        Text(L("You stay linked. Nothing you posted changes."), color = Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
        prog?.let {
          LinearProgressIndicator(progress = { it }, color = Blue, trackColor = Color.White.copy(0.12f),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(6.dp).clip(CircleShape))
        }
        err?.let { Text(it, color = Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp)) }
      }
    },
    confirmButton = {
      TextButton({ s.installUpdate() }, enabled = prog == null) {
        Text(if (prog != null) L("Downloading") else L("Update"), color = if (prog != null) Faint else Blue, fontWeight = FontWeight.SemiBold)
      }
    },
    dismissButton = { TextButton({ open = false }) { Text(L("Later")) } },
    containerColor = Color(0xFF17171F), shape = RoundedCornerShape(28.dp),
  )
}

// ---------------- bottom tabs ----------------
@Composable
private fun BottomNav(s: Studio) {
  val posts by s.showPosts.collectAsState()
  val settings by s.showSettings.collectAsState()
  val count by s.posts.collectAsState()
  val conn by s.connection.collectAsState()
  val current = when { posts -> "posts"; settings -> "settings"; else -> "upload" }
  val warn = when (conn) { "online", "unlinked" -> null; "offline" -> Danger; else -> Color(0xFFFFC857) }
  Column(Modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(0.08f)))
    Row(Modifier.fillMaxWidth().height(70.dp)) {
      NavItem(painterResource(R.drawable.ic_upload), L("Upload"), current == "upload") { s.openTab("upload") }
      NavItem(painterResource(R.drawable.ic_posts), L("Your posts"), current == "posts", badge = count.size.takeIf { it > 0 }) { s.openTab("posts") }
      NavItem(rememberVectorPainter(Icons.Rounded.Settings), L("Settings"), current == "settings", dot = warn) { s.openTab("settings") }
    }
  }
}

@Composable
private fun RowScope.NavItem(icon: Painter, label: String, selected: Boolean, badge: Int? = null, dot: Color? = null, onClick: () -> Unit) {
  val tint = if (selected) Color.White else Faint
  Column(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.width(56.dp).height(3.dp).clip(CircleShape).background(if (selected) Color.White else Color.Transparent))
    Spacer(Modifier.height(10.dp))
    Box {
      Icon(icon, label, tint = tint, modifier = Modifier.size(26.dp))
      if (badge != null) Text("$badge", color = Ink, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-5).dp).clip(CircleShape).background(Color.White).padding(horizontal = 5.dp))
      if (dot != null) Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(9.dp).clip(CircleShape).background(dot))
    }
    Spacer(Modifier.height(4.dp))
    Text(label, color = tint, fontSize = 12.sp)
  }
}

// ---------------- settings ----------------
@Composable
private fun SettingsScreen(s: Studio) {
  val state by s.connection.collectAsState()
  val me by s.me.collectAsState()
  val linked by s.linked.collectAsState()
  var askLogout by remember { mutableStateOf(false) }
  val ctx = LocalContext.current
  val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }
  val (color, status) = if (!linked) Faint to L("Link your account to start posting") else when (state) {
    "online" -> Teal to L("Connected and ready to post")
    "offline" -> Danger to L("Can't reach WhatsApp. Retrying…")
    else -> Color(0xFFFFC857) to L("Connecting to WhatsApp…")
  }
  var pickLang by rememberSaveable { mutableStateOf(false) }
  if (pickLang) { LanguageScreen(s, onBack = { pickLang = false }); return }
  BackHandler { s.openTab("upload") }

  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(L("Settings"), color = Color.White, fontSize = 32.sp, fontFamily = Display, fontStyle = FontStyle.Italic,
      modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
    Column(Modifier.fillMaxWidth().glass(24.dp).padding(18.dp)) {
      Text(L("YOUR WHATSAPP"), color = Faint, fontSize = 11.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium)
      Text(if (!linked) L("Not linked yet") else me?.let { "+$it" } ?: L("Linked"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(status, color = Soft, fontSize = 14.sp)
      }
      if (linked) Text(L("Shows in WhatsApp → Linked devices as \"Chrome (Lumi)\"."), color = Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
      else PrimaryButton(L("Link account"), { s.askLink() }, modifier = Modifier.padding(top = 14.dp))
    }
    SettingRow(L("Language"), Lang.options.first { it.first == Lang.code }.second) { pickLang = true }
    SettingRow(L("Help and privacy"), L("FAQ, privacy policy and terms")) { s.showHelp.value = true }
    if (linked) SettingRow(L("Log out"), L("Unlink this WhatsApp from Lumi"), titleColor = Danger) { askLogout = true }
    Text("Lumi $version · Pocketlight", color = Faint, fontSize = 12.sp, textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 20.dp))
  }
  if (askLogout) AlertDialog(
    onDismissRequest = { askLogout = false },
    title = { Text(L("Log out?")) },
    text = { Text(L("Lumi signs out of WhatsApp so you can link another number. Statuses you already posted stay up for 24 hours, and you won't be able to delete them from Lumi.")) },
    confirmButton = { TextButton({ askLogout = false; s.openTab("upload"); s.unlink() }) { Text(L("Log out"), color = Danger) } },
    dismissButton = { TextButton({ askLogout = false }) { Text(L("Cancel")) } },
    containerColor = Color(0xFF17171F), shape = RoundedCornerShape(28.dp),
  )
}

@Composable
private fun SettingRow(title: String, sub: String, titleColor: Color = Color.White, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
  Row(Modifier.fillMaxWidth().glass(20.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, color = titleColor, fontSize = 15.sp, fontWeight = FontWeight.Medium)
      Text(sub, color = Soft, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
    if (trailing != null) trailing() else Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Faint, modifier = Modifier.size(18.dp))
  }
}

// ---------------- help ----------------
private class Faq(val q: String, val a: String)
private const val SITE = "https://simpletoolsco.github.io/lumi"

private fun openLink(ctx: android.content.Context, url: String) {
  try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
}

@Composable
private fun HelpScreen(s: Studio) {
  val ctx = LocalContext.current
  val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }
  val faqs by produceState<List<Faq>>(emptyList(), Lang.code) {
    value = withContext(Dispatchers.IO) {
      val a = org.json.JSONArray((runCatching { ctx.assets.open("faq.${Lang.code}.json") }.getOrNull() ?: ctx.assets.open("faq.json")).bufferedReader().readText())
      List(a.length()) { i -> a.getJSONObject(i).let { Faq(it.getString("q"), it.getString("a")) } }
    }
  }
  var open by remember { mutableStateOf<Int?>(null) }
  BackHandler { s.showHelp.value = false }

  Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
      RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, L("Back"), { s.showHelp.value = false })
      Spacer(Modifier.width(14.dp))
      Text(L("Help"), color = Color.White, fontSize = 32.sp, fontFamily = Display, fontStyle = FontStyle.Italic)
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      item {
        Text(L("Answers to what people ask most."), color = Soft, fontSize = 14.sp, lineHeight = 20.sp,
          modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp))
      }
      items(faqs.size, key = { "q:$it" }) { i ->
        val isOpen = open == i
        Column(Modifier.fillMaxWidth().glass(20.dp).clickable { open = if (isOpen) null else i }.padding(horizontal = 16.dp, vertical = 13.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(faqs[i].q, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Icon(if (isOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = Faint, modifier = Modifier.size(20.dp))
          }
          if (isOpen) Text(faqs[i].a, color = Color.White.copy(0.72f), fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp))
        }
      }
      item {
        Text("MORE", color = Faint, fontSize = 11.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 2.dp))
      }
      val links = listOf(
        L("Privacy policy") to "$SITE/privacy/",
        L("Terms of service") to "$SITE/terms/",
        L("Open source licenses") to "$SITE/licenses/",
        L("Email us") to "mailto:crisp.status.app@gmail.com",
      )
      items(links.size, key = { "l:$it" }) { i ->
        Row(
          Modifier.fillMaxWidth().glass(20.dp).clickable { openLink(ctx, links[i].second) }.padding(horizontal = 16.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(links[i].first, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
          Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Faint, modifier = Modifier.size(18.dp))
        }
      }
      item {
        Text("Lumi $version · Pocketlight", color = Faint, fontSize = 12.sp,
          modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 24.dp), textAlign = TextAlign.Center)
      }
    }
  }
}

// ---------------- launch animation ----------------
private class Mote(val angle: Float, val dist: Float, val delay: Float, val size: Float, val violet: Boolean)

private fun DrawScope.starShape(c: Offset, s: Float, color: Color, waist: Float = 0.17f) {
  val w = s * waist
  val path = Path().apply {
    moveTo(c.x, c.y - s); lineTo(c.x + w, c.y - w); lineTo(c.x + s, c.y); lineTo(c.x + w, c.y + w)
    lineTo(c.x, c.y + s); lineTo(c.x - w, c.y + w); lineTo(c.x - s, c.y); lineTo(c.x - w, c.y - w); close()
  }
  drawPath(path, color)
}

/**
 * Plays when Lumi starts, about 2 seconds, all drawn in code: specks of light swirl in from the edges and feed the orb
 * ring as it draws itself, the sparkle bursts out with rays and a shockwave, the glass fills and catches a glint, the
 * name comes into focus letter by letter with a shine running over it, then the orb opens like a portal onto the app.
 * A tap skips it, and it's skipped when the phone has animations turned off.
 */
@Composable
internal fun LaunchIntro(pro: Boolean, onDone: () -> Unit) {
  val ctx = LocalContext.current
  val off = remember { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
  val t = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    if (off) { onDone(); return@LaunchedEffect }
    t.animateTo(1f, tween(2100, easing = LinearEasing))
    onDone()
  }
  val motes = remember {
    val r = kotlin.random.Random(11)
    List(38) { Mote(r.nextFloat() * 360f, 0.55f + r.nextFloat() * 0.6f, r.nextFloat(), 1.2f + r.nextFloat() * 2.4f, r.nextFloat() < 0.45f) }
  }
  val p = t.value
  // Each part runs over its own slice of the timeline (0..1), eased.
  fun part(from: Float, to: Float, ease: Easing = FastOutSlowInEasing) = ease.transform(((p - from) / (to - from)).coerceIn(0f, 1f))
  val back = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)          // a little overshoot, then settle
  val aura = part(0f, 0.40f)
  val ring = part(0.16f, 0.46f, CubicBezierEasing(0.65f, 0f, 0.35f, 1f))
  val ringPop = part(0.16f, 0.52f, back)
  val burst = part(0.43f, 0.72f, LinearOutSlowInEasing)
  val wave2 = part(0.47f, 0.80f, LinearOutSlowInEasing)
  val spark = part(0.43f, 0.58f, back)
  val fill = part(0.45f, 0.64f)
  val glint = part(0.55f, 0.77f, LinearEasing)
  val tw1 = part(0.60f, 0.80f, LinearEasing)
  val tw2 = part(0.67f, 0.86f, LinearEasing)
  val bloom = part(0.26f, 0.50f) * (1f - 0.5f * part(0.62f, 0.85f))
  val shine = part(0.66f, 0.88f, LinearEasing)
  val proTint = part(0.74f, 0.92f)
  val line = part(0.68f, 0.86f)
  val lift = part(0.82f, 0.95f)
  val exit = part(0.85f, 1f, FastOutLinearInEasing)
  val orbUp = with(LocalDensity.current) { 44.dp.toPx() }
  val lavender = Color(0xFFB4A2FF)

  Box(
    Modifier.fillMaxSize()
      .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
      .drawWithContent {
        drawContent()
        // the portal: a hole opens from the orb and shows the app underneath
        if (exit > 0f) drawCircle(Color.Black, exit * hypot(size.width, size.height), Offset(size.width / 2, size.height / 2 - orbUp), blendMode = BlendMode.DstOut)
      }
      .pointerInput(Unit) { detectTapGestures { onDone() } },
  ) {
    Canvas(Modifier.fillMaxSize()) {
      val c = Offset(size.width / 2, size.height / 2 - orbUp)
      val r = 54.dp.toPx()
      drawRect(Ink)
      // soft colour drifting in the background
      val drift = p * 70f
      val g1 = Offset(size.width * 0.15f + drift, size.height * 0.26f); val g2 = Offset(size.width * 0.88f - drift, size.height * 0.76f)
      drawCircle(Brush.radialGradient(listOf(Teal.copy(0.17f * aura), Color.Transparent), g1, size.width * 0.95f), size.width * 0.95f, g1)
      drawCircle(Brush.radialGradient(listOf(Violet.copy(0.22f * aura), Color.Transparent), g2, size.width), size.width, g2)
      // the portal's bright rim
      if (exit > 0f) {
        val hr = exit * hypot(size.width, size.height)
        drawCircle(Brush.sweepGradient(listOf(Teal, lavender, Violet, Teal), c), hr + 3.dp.toPx(), c, alpha = 0.9f * (1f - exit), style = Stroke(6.dp.toPx() * (1f - exit) + 1f))
      }
      // specks of light swirl in and land on the ring
      val reach = hypot(size.width, size.height) * 0.5f
      for (m in motes) {
        val q = ((p - m.delay * 0.16f) / 0.30f).coerceIn(0f, 1f)
        if (q <= 0f || q >= 1f) continue
        fun at(k: Float): Offset {
          val e = k * k
          val d = reach * m.dist * (1f - e) + r * e
          val a = Math.toRadians((m.angle + 150f * e).toDouble())
          return Offset(c.x + cos(a).toFloat() * d, c.y + sin(a).toFloat() * d)
        }
        val head = at(q); val tail = at((q - 0.12f).coerceAtLeast(0f))
        val a = (q / 0.2f).coerceAtMost(1f) * (1f - ((q - 0.85f) / 0.15f).coerceIn(0f, 1f))
        val col = if (m.violet) lavender else Teal
        val px = m.size.dp.toPx()
        if (tail != head) drawLine(Brush.linearGradient(listOf(Color.Transparent, col.copy(0.75f * a)), tail, head), tail, head, px * 0.7f, StrokeCap.Round)
        drawCircle(col.copy(0.22f * a), px * 2.6f, head)
        drawCircle(Color.White.copy(0.9f * a), px * 0.6f, head)
      }
      // glow behind the orb
      if (bloom > 0f) drawCircle(Brush.radialGradient(listOf(Teal.copy(0.42f * bloom), Violet.copy(0.22f * bloom), Color.Transparent), c, r * 3.4f), r * 3.4f, c)

      val k = 1f - lift
      withTransform({ val s = 1f + 0.18f * lift; scale(s, s, c) }) {
        val rr = r * (0.86f + 0.14f * ringPop)
        val tl = Offset(c.x - rr, c.y - rr); val sz = Size(rr * 2, rr * 2)
        // glass
        if (fill > 0f) {
          drawCircle(Brush.radialGradient(listOf(Teal.copy(0.10f), Violet.copy(0.34f)), Offset(c.x - rr * 0.3f, c.y - rr * 0.3f), rr * 1.4f), rr * 0.94f, c, alpha = fill * k)
          drawOval(Brush.verticalGradient(listOf(Color.White.copy(0.24f), Color.Transparent), c.y - rr * 0.86f, c.y - rr * 0.2f),
            Offset(c.x - rr * 0.56f, c.y - rr * 0.86f), Size(rr * 1.12f, rr * 0.62f), alpha = fill * k)
        }
        // the ring draws itself behind a bright head
        if (ring > 0f) {
          drawArc(Brush.sweepGradient(listOf(Teal, Violet, Teal), c), -90f, 360f * ring, false, tl, sz, alpha = 0.22f * k, style = Stroke(r * 0.32f, cap = StrokeCap.Round))
          drawArc(Brush.sweepGradient(listOf(Teal, Color(0xFF8FD8FF), Violet, lavender, Teal), c), -90f, 360f * ring, false, tl, sz, alpha = k, style = Stroke(r * 0.085f, cap = StrokeCap.Round))
          if (ring < 1f) {
            val ha = Math.toRadians((-90f + 360f * ring).toDouble())
            val hp = Offset(c.x + cos(ha).toFloat() * rr, c.y + sin(ha).toFloat() * rr)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(0.95f * k), Teal.copy(0.5f * k), Color.Transparent), hp, r * 0.38f), r * 0.38f, hp)
          }
        }
        // the burst: two shockwaves, rays and a flash
        if (burst > 0f && burst < 1f) {
          val fade = 1f - burst
          drawCircle(Color.White.copy(0.55f * fade * k), rr * (1f + 2.4f * burst), c, style = Stroke(3.dp.toPx() * fade + 0.5f))
          for (i in 0 until 12) {
            val ang = Math.toRadians((i * 30f + 15f + 25f * burst).toDouble())
            val dir = Offset(cos(ang).toFloat(), sin(ang).toFloat())
            val len = rr * (if (i % 2 == 0) 1.9f else 1.2f) * burst
            val s0 = c + dir * (rr * 0.75f + len * 0.3f); val s1 = c + dir * (rr * 0.85f + len)
            drawLine(Brush.linearGradient(listOf(Color.White.copy(0.8f * fade * k), Color.Transparent), s0, s1), s0, s1, 2.2.dp.toPx() * fade + 0.4f, StrokeCap.Round)
          }
          drawCircle(Brush.radialGradient(listOf(Color.White.copy(0.5f * fade * fade * k), Color.Transparent), c, rr * 1.6f), rr * 1.6f, c)
        }
        if (wave2 > 0f && wave2 < 1f) drawCircle(Teal.copy(0.45f * (1f - wave2) * k), rr * (1f + 3.4f * wave2), c, style = Stroke(2.dp.toPx() * (1f - wave2) + 0.5f))
        // the sparkle pops in with a quarter turn
        if (spark > 0f) {
          drawCircle(Brush.radialGradient(listOf(Color.White.copy(0.45f * k), Color.Transparent), c, rr * 0.75f * spark), rr * 0.75f * spark, c)
          rotate(-90f * (1f - spark), c) { starShape(c, rr * 0.62f * spark, Color.White.copy(k)) }
        }
        // a glint sweeps across the glass once
        if (glint in 0.01f..0.99f) {
          val gp = Offset(c.x - rr + glint * rr * 2, c.y - rr * 0.35f)
          drawCircle(Brush.radialGradient(listOf(Color.White.copy(0.5f * (1f - abs(glint - 0.5f) * 2f) * k), Color.Transparent), gp, rr * 0.5f), rr * 0.5f, gp)
        }
        // two small twinkles
        if (tw1 in 0.001f..0.999f) starShape(Offset(c.x + rr * 1.02f, c.y - rr * 0.92f), rr * 0.2f * sin(PI * tw1).toFloat(), Color.White.copy(0.9f * k), 0.12f)
        if (tw2 in 0.001f..0.999f) starShape(Offset(c.x - rr * 1.12f, c.y + rr * 0.62f), rr * 0.13f * sin(PI * tw2).toFloat(), lavender.copy(0.9f * k), 0.12f)
      }
    }

    // the name comes into focus letter by letter, with a shine running over it
    Column(Modifier.align(Alignment.Center).offset(y = 64.dp).graphicsLayer { val s = 1f + 0.10f * lift; scaleX = s; scaleY = s; alpha = 1f - lift },
      horizontalAlignment = Alignment.CenterHorizontally) {
      Row(Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        if (pro && proTint > 0f) drawRect(Brush.linearGradient(listOf(Color(0xFF6EE7D0), lavender, Color(0xFFFFE2A8)), Offset.Zero, Offset(size.width, size.height)),
          alpha = proTint, blendMode = BlendMode.SrcAtop)
        if (shine in 0.001f..0.999f) {
          val band = size.width * 0.45f; val x = -band + shine * (size.width + band * 2)
          drawRect(Brush.linearGradient(listOf(Color.Transparent, Teal.copy(0.9f), Color.White, lavender.copy(0.9f), Color.Transparent), Offset(x - band, 0f), Offset(x + band, size.height * 0.4f)),
            blendMode = BlendMode.SrcAtop)
        }
      }) {
        "Lumi".forEachIndexed { i, ch ->
          val a = part(0.50f + i * 0.05f, 0.68f + i * 0.05f)
          Text(ch.toString(), color = Color.White, fontSize = 54.sp, fontFamily = Display, fontStyle = FontStyle.Italic,
            modifier = Modifier.graphicsLayer { alpha = a; translationY = (1f - a) * 26.dp.toPx(); val s = 0.8f + 0.2f * a; scaleX = s; scaleY = s }
              .blur(((1f - a) * 10f).dp, BlurredEdgeTreatment.Unbounded))
        }
      }
      Box(Modifier.padding(top = 2.dp).width(120.dp * line).height(1.5.dp)
        .background(Brush.horizontalGradient(listOf(Color.Transparent, Teal.copy(0.8f), lavender.copy(0.8f), Color.Transparent))))
    }
  }
}
