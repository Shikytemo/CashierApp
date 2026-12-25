package com.a3cell.kasir

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay

// Motion system (Kaii 2026-12-24): blur-focus screen switch like Kaimux,
// sliding indicators, press scale, count-up numbers, staggered entrances.
// Durations honour the system animator scale (0 = reduced motion).
object Motion {
    var scale = 1f
    fun d(ms: Int) = (ms * scale).toInt().coerceAtLeast(0)
}

@Composable
fun rememberMotionScale() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        Motion.scale = try {
            Settings.Global.getFloat(ctx.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (e: Exception) { 1f }
    }
}

// Press feedback: scale to 0.97 with a spring while pressed.
fun Modifier.pressScale(min: Float = 0.97f): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) min else 1f,
        spring(dampingRatio = 0.55f, stiffness = 700f), label = "press")
    this.graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = interaction, indication = null) {}
}

// Clickable with press-scale + no ripple (cards/buttons keep Sfx via caller).
fun Modifier.pressClickable(min: Float = 0.98f, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) min else 1f,
        spring(dampingRatio = 0.55f, stiffness = 700f), label = "press")
    this.graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = interaction, indication = null) { onClick() }
}

// Staggered entrance: fade + rise, delayed by index.
fun Modifier.staggerIn(index: Int): Modifier = composed {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(Motion.d(index * 45).toLong())
        p.animateTo(1f, tween(Motion.d(340), easing = FastOutSlowInEasing))
    }
    this.alpha(p.value).graphicsLayer { translationY = (1f - p.value) * 26f }
}

// Blur-focus enter for a whole screen (API 31+ blur, fade fallback below).
fun Modifier.blurFocusIn(): Modifier = composed {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(Motion.d(280), easing = FastOutSlowInEasing)) }
    val m = this.alpha(0.25f + 0.75f * p.value)
        .graphicsLayer {
            val s = 0.985f + 0.015f * p.value; scaleX = s; scaleY = s
            translationY = (1f - p.value) * 14f
        }
    if (Build.VERSION.SDK_INT >= 31) m.blur(((1f - p.value) * 10f).dp) else m
}

// Animated money: counts between values (omzet, totals, statistik).
@Composable
fun AnimatedMoney(amount: Long, fontSize: Int, color: Color,
                  fontFamily: androidx.compose.ui.text.font.FontFamily = Outfit,
                  modifier: Modifier = Modifier) {
    val anim = remember { Animatable(0f) }
    var from by remember { mutableStateOf(0L) }
    LaunchedEffect(amount) {
        from = (from + ((amount - from) * anim.value).toLong())
        anim.snapTo(0f)
        anim.animateTo(1f, tween(Motion.d(650), easing = FastOutSlowInEasing))
    }
    val shown = from + ((amount - from) * anim.value).toLong()
    Text(rp(shown), fontFamily = fontFamily, fontWeight = FontWeight.Bold,
        fontSize = fontSize.sp, color = color, modifier = modifier, maxLines = 1)
}

// Qty number roll (vertical slide on change).
@Composable
fun RollingNumber(value: Int, color: Color) {
    AnimatedContent(value, transitionSpec = {
        val dir = if (targetState > initialState) 1 else -1
        (slideInVertically(tween(Motion.d(180))) { it * dir } + fadeIn(tween(Motion.d(180))))
            .togetherWith(slideOutVertically(tween(Motion.d(180))) { -it * dir } + fadeOut(tween(Motion.d(120))))
    }, label = "qty") { v ->
        Text(v.toString(), fontFamily = Hanken, fontWeight = FontWeight.Bold,
            fontSize = 15.sp, color = color)
    }
}

// Dialog with scale+fade entrance over the system dim scrim.
@Composable
fun A3Dialog(onDismiss: () -> Unit, title: String,
             confirmText: String? = null, confirmColor: Color = C.Primary,
             onConfirm: (() -> Unit)? = null,
             dismissText: String, onDismissClick: (() -> Unit)? = null,
             content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val p = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            p.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 420f))
        }
        Column(Modifier.fillMaxWidth()
            .graphicsLayer {
                val s = 0.92f + 0.08f * p.value; scaleX = s; scaleY = s
                alpha = p.value; translationY = (1f - p.value) * 30f
            }
            .background(C.Card, RoundedCornerShape(20.dp))
            .padding(20.dp)) {
            Text(title, fontFamily = Outfit, fontWeight = FontWeight.Bold,
                fontSize = 18.sp, color = C.Text)
            Spacer(Modifier.height(12.dp))
            // 400dp cap keeps title+buttons on screen on 640dp-tall phones
            // (tall dialogs like Pengeluaran scroll inside instead).
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                content()
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { (onDismissClick ?: onDismiss)() }) {
                    Text(dismissText, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, color = C.Muted)
                }
                if (confirmText != null && onConfirm != null) {
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = onConfirm) {
                        Text(confirmText, fontFamily = Hanken, fontWeight = FontWeight.Bold, color = confirmColor)
                    }
                }
            }
        }
    }
}
