package com.a3cell.kasir

// Tema Terang (Crimson) & Dark & Gold + font.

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

// Theme palette (design v2): light Crimson Signal / dark Dark & Gold.
// Vars are swapped by applyTheme() before composition reads them; every
// screen/dialog/nav reads C.* so the whole app follows the chosen theme.
object C {
    var dark = false
    var Canvas = Color(0xFFF9F9F9); var Card = Color(0xFFFFFFFF)
    var Border = Color(0xFFE3BDBF); var Text = Color(0xFF1A1C1C); var Muted = Color(0xFF5B4041)
    var Primary = Color(0xFF95002A); var PrimaryContainer = Color(0xFFBE123C)
    var OnPrimary = Color(0xFFFFFFFF); var OnPrimaryContainer = Color(0xFFFFD0D2)
    var Secondary = Color(0xFF006398); var SecondaryContainer = Color(0xFFE0F2FE)
    var OnSecondary = Color(0xFFFFFFFF); var OnSecondaryContainer = Color(0xFF00476E)
    var Success = Color(0xFF006A61); var SuccessContainer = Color(0xFFD2F4EE)
    var OnSuccess = Color(0xFFFFFFFF); var OnSuccessContainer = Color(0xFF003732)
    var Warning = Color(0xFF8F4A00); var WarningContainer = Color(0xFFFFE2C4)
    var OnWarningContainer = Color(0xFF4A2400); var WarningText = Color(0xFF8F4A00)
    var SurfaceLow = Color(0xFFF3F3F3); var SurfaceContainer = Color(0xFFEEEEEE)
    var NavIndicator = Color(0xFFFFDADB) // surface-variant
    var Error = Color(0xFFBA1A1A)
    // Receipt paper always stays light, in both themes.
    val Paper = Color(0xFFFFFFFF); val PaperText = Color(0xFF1A1C1C); val PaperBorder = Color(0xFFE3BDBF)
}
fun applyTheme(dark: Boolean) {
    C.dark = dark
    if (!dark) {
        C.Canvas = Color(0xFFF9F9F9); C.Card = Color(0xFFFFFFFF)
        C.Border = Color(0xFFE3BDBF); C.Text = Color(0xFF1A1C1C); C.Muted = Color(0xFF5B4041)
        C.Primary = Color(0xFF95002A); C.PrimaryContainer = Color(0xFFBE123C)
        C.OnPrimary = Color(0xFFFFFFFF); C.OnPrimaryContainer = Color(0xFFFFD0D2)
        C.Secondary = Color(0xFF006398); C.SecondaryContainer = Color(0xFFE0F2FE)
        C.OnSecondary = Color(0xFFFFFFFF); C.OnSecondaryContainer = Color(0xFF00476E)
        C.Success = Color(0xFF006A61); C.SuccessContainer = Color(0xFFD2F4EE)
        C.OnSuccess = Color(0xFFFFFFFF); C.OnSuccessContainer = Color(0xFF003732)
        C.Warning = Color(0xFF8F4A00); C.WarningContainer = Color(0xFFFFE2C4)
        C.OnWarningContainer = Color(0xFF4A2400); C.WarningText = Color(0xFF8F4A00)
        C.SurfaceLow = Color(0xFFF3F3F3); C.SurfaceContainer = Color(0xFFEEEEEE)
        C.NavIndicator = Color(0xFFFFDADB)
        C.Error = Color(0xFFBA1A1A)
    } else {
        // Dark & Gold tokens from design v2.
        C.Canvas = Color(0xFF141310); C.Card = Color(0xFF0F0E0B)
        C.Border = Color(0xFF4D4635); C.Text = Color(0xFFE6E2DC); C.Muted = Color(0xFFD0C5AF)
        C.Primary = Color(0xFFF2CA50); C.PrimaryContainer = Color(0xFFD4AF37)
        C.OnPrimary = Color(0xFF3C2F00); C.OnPrimaryContainer = Color(0xFF554300)
        C.Secondary = Color(0xFF7BD0FF); C.SecondaryContainer = Color(0xFF00A6E0)
        C.OnSecondary = Color(0xFF00354A); C.OnSecondaryContainer = Color(0xFF00374D)
        C.Success = Color(0xFF006A61); C.SuccessContainer = Color(0xFFD2F4EE)
        C.OnSuccess = Color(0xFFFFFFFF); C.OnSuccessContainer = Color(0xFF003732)
        C.Warning = Color(0xFF8F4A00); C.WarningContainer = Color(0xFFFFE2C4)
        C.OnWarningContainer = Color(0xFF4A2400); C.WarningText = Color(0xFFFFC46B)
        C.SurfaceLow = Color(0xFF1D1B18); C.SurfaceContainer = Color(0xFF211F1C)
        C.NavIndicator = Color(0xFF4D4635)
        C.Error = Color(0xFFFFB4AB)
    }
}
fun onColorFor(bg: Color): Color = when (bg) {
    C.Primary, C.PrimaryContainer -> C.OnPrimary
    C.Secondary, C.SecondaryContainer -> if (C.dark) C.OnSecondary else Color.White
    C.Success -> C.OnSuccess
    else -> Color.White
}
val Outfit = FontFamily(Font(R.font.outfit_semibold, FontWeight.SemiBold), Font(R.font.outfit_bold, FontWeight.Bold))
val Hanken = FontFamily(
    Font(R.font.hanken_regular, FontWeight.Normal), Font(R.font.hanken_medium, FontWeight.Medium),
    Font(R.font.hanken_semibold, FontWeight.SemiBold), Font(R.font.hanken_bold, FontWeight.Bold)
)
val Mono = FontFamily(Font(R.font.redhatmono_medium, FontWeight.Medium), Font(R.font.redhatmono_bold, FontWeight.Bold))

fun statusColors(status: String): Pair<Color, Color> = when (status) {
    "Lunas", "Selesai" -> C.SuccessContainer to C.OnSuccessContainer
    "Sebagian" -> C.SecondaryContainer to C.OnSecondaryContainer
    "Belum Lunas" -> C.WarningContainer to C.OnWarningContainer
    "Dikerjakan" -> C.SecondaryContainer to C.OnSecondaryContainer
    "Menunggu" -> C.WarningContainer to C.OnWarningContainer
    "VOID" -> C.WarningContainer to C.OnWarningContainer
    else -> C.SurfaceContainer to C.Muted
}
