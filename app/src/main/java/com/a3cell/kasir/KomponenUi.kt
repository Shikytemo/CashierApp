package com.a3cell.kasir

// Komponen UI bersama (card, badge, tombol, field, segmented).

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.FileOutputStream
import java.net.URLEncoder
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.util.UUID
import java.util.Calendar

@Composable
fun A3Card(modifier: Modifier = Modifier, bg: Color = C.Card, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().background(bg, RoundedCornerShape(16.dp))
        .border(1.dp, C.Border, RoundedCornerShape(16.dp))
        .then(if (onClick != null) Modifier.pressClickable(0.98f) { Sfx.tap(); onClick() } else Modifier)
    Column(m.padding(16.dp), content = content)
}

@Composable
fun Badge(text: String, bg: Color, fg: Color) {
    Box(Modifier.background(bg, RoundedCornerShape(999.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = fg, maxLines = 1)
    }
}

@Composable
fun PillButton(text: String, bg: Color, fg: Color? = null, icon: ImageVector? = null,
               modifier: Modifier = Modifier, enabled: Boolean = true,
               successSound: Boolean = false, onClick: () -> Unit) {
    val content = fg ?: onColorFor(bg)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressS by animateFloatAsState(if (pressed) 0.96f else 1f,
        spring(dampingRatio = 0.55f, stiffness = 700f), label = "btnPress")
    Button(onClick = { if (successSound) Sfx.success() else Sfx.tap(); onClick() },
        interactionSource = interaction,
        enabled = enabled, modifier = modifier.height(48.dp)
            .graphicsLayer { scaleX = pressS; scaleY = pressS },
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = content,
            disabledContainerColor = bg.copy(alpha = 0.4f), disabledContentColor = content),
        contentPadding = PaddingValues(horizontal = 16.dp)) {
        if (icon != null) { Icon(icon, null, Modifier.size(19.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
          hint: String = "", keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true) {
    Column(modifier) {
        Text(label, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = C.Muted)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = value, onValueChange = onChange, modifier = Modifier.fillMaxWidth(),
            placeholder = { if (hint.isNotEmpty()) Text(hint, fontFamily = Hanken, fontSize = 14.sp, color = C.Muted.copy(alpha = .6f)) },
            shape = RoundedCornerShape(12.dp), singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            textStyle = TextStyle(fontFamily = Hanken, fontSize = 15.sp, color = C.Text),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = C.Primary, unfocusedBorderColor = C.Border,
                focusedContainerColor = C.Card, unfocusedContainerColor = C.Card,
                cursorColor = C.Primary))
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, activeColor: Color = C.Primary, onSelect: (Int) -> Unit) {
    val density = LocalDensity.current
    var rowW by remember { mutableStateOf(0) }
    val segW = if (options.isEmpty()) 0f else (rowW - with(density) { 8.dp.toPx() }) / options.size
    val indX by animateFloatAsState(selected * segW,
        spring(dampingRatio = 0.85f, stiffness = 380f), label = "segInd")
    val indColor by androidx.compose.animation.animateColorAsState(activeColor,
        androidx.compose.animation.core.tween(Motion.d(240)), label = "segColor")
    Box(Modifier.fillMaxWidth().background(C.SurfaceContainer, RoundedCornerShape(999.dp))
        .onSizeChanged { rowW = it.width }.padding(4.dp)) {
        if (segW > 0f) Box(Modifier.offset(x = with(density) { indX.toDp() })
            .width(with(density) { segW.toDp() }).height(38.dp)
            .background(indColor, RoundedCornerShape(999.dp)))
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                val active = i == selected
                val labelColor by androidx.compose.animation.animateColorAsState(
                    if (active) onColorFor(activeColor) else C.Muted,
                    androidx.compose.animation.core.tween(Motion.d(200)), label = "segLabel")
                Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(999.dp))
                    .clickable { Sfx.tap(); onSelect(i) }, contentAlignment = Alignment.Center) {
                    Text(label, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun SectionTitle(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = C.Text,
            modifier = Modifier.weight(1f))
        if (action != null && onAction != null)
            Text(action, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                color = C.Primary, modifier = Modifier.clickable { Sfx.tap(); onAction() }.padding(4.dp))
    }
}

@Composable
fun TxRow(code: String, status: String, lang: String, title: String, meta: String, amount: Long,
          seed: Boolean, index: Int = 0, onClick: () -> Unit) {
    val (bg, fg) = statusColors(status)
    A3Card(modifier = Modifier.staggerIn(index), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(code, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = C.Muted)
            Spacer(Modifier.width(8.dp)); Badge(statusLabel(lang, status), bg, fg)
            if (seed) { Spacer(Modifier.width(6.dp)); Badge(tr(lang, "example"), C.SurfaceContainer, C.Muted) }
            Spacer(Modifier.weight(1f))
            Text(rp(amount), fontFamily = Hanken, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = C.Text)
        }
        Spacer(Modifier.height(6.dp))
        Text(title, fontFamily = Hanken, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = C.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(meta, fontFamily = Hanken, fontSize = 12.sp, color = C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BackHeader(title: String, sub: String, lang: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(C.Card, RoundedCornerShape(999.dp))
            .border(1.dp, C.Border, RoundedCornerShape(999.dp)).clickable { Sfx.tap(); onBack() },
            contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ArrowBack, tr(lang, "back"), tint = C.Text, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = C.Text)
            Text(sub, fontFamily = Mono, fontSize = 12.sp, color = C.Muted)
        }
    }
}

// ---------- shared page scaffold ----------
@Composable
fun SubScreen(title: String, sub: String, lang: String, onBack: () -> Unit,
              content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackHeader(title, sub, lang, onBack)
        content()
        Spacer(Modifier.height(8.dp))
    }
}
