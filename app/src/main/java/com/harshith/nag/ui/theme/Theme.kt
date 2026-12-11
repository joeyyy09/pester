package com.harshith.nag.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.harshith.nag.R

object C {
    val Bg = Color(0xFF0B0B0C)
    val S1 = Color(0xFF141416)
    val S2 = Color(0xFF1A1A1C)
    val S3 = Color(0xFF1E1E21)
    val Line = Color(0xFF2A2A2D)
    val Line2 = Color(0xFF34343A)
    val Missed = Color(0xFF4A4A50)
    val Text = Color(0xFFF5F2EE)
    val Muted = Color(0xFF9A958F)
    val Ember = Color(0xFFFF6B2C)
    val EmberDeep = Color(0xFFA9441C)
    val EmberDim = Color(0xFF5A2A16)
    val Red = Color(0xFFFF3B1F)
}

val Grotesk = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

object T {
    val h1 = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 36.sp, letterSpacing = (-0.5).sp, color = C.Text)
    val h2 = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.3).sp, color = C.Text)
    val h3 = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = C.Text)
    val body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = C.Text)
    val small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, color = C.Muted)
    val label = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.2.sp, color = C.Muted)
    val button = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = C.Text)
}

@Composable
fun NagTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Ember, onPrimary = C.Bg, background = C.Bg, onBackground = C.Text,
            surface = C.S1, onSurface = C.Text, surfaceVariant = C.S2, onSurfaceVariant = C.Muted,
            outline = C.Line2, secondary = C.Ember, onSecondary = C.Bg,
            surfaceContainerHigh = C.S2, surfaceContainer = C.S1, surfaceContainerHighest = C.S3,
        ),
        content = content,
    )
}
