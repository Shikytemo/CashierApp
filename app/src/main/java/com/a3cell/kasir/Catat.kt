package com.a3cell.kasir

// Layar Catat: form penjualan & form servis.

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Calendar
import java.util.UUID

@Composable
fun CatatScreen(h: Holder, nav: Nav, tick: Int) {
    val lang = h.data.settings.lang
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr(lang, "recordTx"), fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = C.Text)
        Text(tr(lang, "recordSub"), fontFamily = Hanken, fontSize = 14.sp, color = C.Muted)
        Segmented(listOf(tr(lang, "sale"), tr(lang, "service")), nav.catatMode,
            if (nav.catatMode == 0) C.Primary else C.Secondary) { nav.catatMode = it }
        AnimatedContent(nav.catatMode, transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (fadeIn(tween(Motion.d(220))) +
                slideInHorizontally(tween(Motion.d(280), easing = FastOutSlowInEasing)) { it / 6 * dir })
                .togetherWith(fadeOut(tween(Motion.d(110))) +
                    slideOutHorizontally(tween(Motion.d(160))) { -it / 8 * dir })
        }, label = "catatMode") { mode ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (mode == 0) SaleForm(h, nav, tick) else ServiceForm(h, nav, tick)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}


