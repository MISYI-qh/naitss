package id.misyi.naitss.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val Dark = darkColorScheme(
    background = Color(0xFF0C0C0E), surface = Color(0xFF151518), surfaceVariant = Color(0xFF1D1D21),
    onBackground = Color(0xFFF2F2F3), onSurface = Color(0xFFF2F2F3), onSurfaceVariant = Color(0xFF9A9AA2),
    primary = Color(0xFF8B9BFF), onPrimary = Color(0xFF0C0C0E), outline = Color(0xFF2A2A30),
)
private val Light = lightColorScheme(
    background = Color(0xFFF7F7F8), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFEDEDF0),
    onBackground = Color(0xFF111114), onSurface = Color(0xFF111114), onSurfaceVariant = Color(0xFF6B6B73),
    primary = Color(0xFF4A5BE0), onPrimary = Color(0xFFFFFFFF), outline = Color(0xFFE0E0E5),
)

@Composable
fun NaitssTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Typography(),
        content = content,
    )
}

@Composable
fun Logo(dp: Dp) {
    val tint = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(dp)) {
        val s = this.size.minDimension
        val p = Path().apply {
            moveTo(s * 0.22f, s * 0.78f); lineTo(s * 0.22f, s * 0.26f)
            lineTo(s * 0.78f, s * 0.78f); lineTo(s * 0.78f, s * 0.26f)
        }
        drawPath(p, tint, style = Stroke(s * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(accent, s * 0.06f, Offset(s * 0.78f, s * 0.12f))
    }
}

@Composable
fun SendButton(enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg = if (enabled) cs.primary else cs.surfaceVariant
    val fg = if (enabled) cs.onPrimary else cs.onSurfaceVariant
    Box(
        Modifier.size(46.dp).clip(CircleShape).background(bg).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(18.dp)) {
            val s = this.size.minDimension
            val w = 5f
            drawLine(fg, Offset(s / 2, s * 0.92f), Offset(s / 2, s * 0.1f), w, StrokeCap.Round)
            drawLine(fg, Offset(s / 2, s * 0.1f), Offset(s * 0.12f, s * 0.5f), w, StrokeCap.Round)
            drawLine(fg, Offset(s / 2, s * 0.1f), Offset(s * 0.88f, s * 0.5f), w, StrokeCap.Round)
        }
    }
}

@Composable
fun Radio(selected: Boolean) {
    val cs = MaterialTheme.colorScheme
    val ring = if (selected) cs.primary else cs.outline
    Canvas(Modifier.size(20.dp)) {
        drawCircle(ring, this.size.minDimension / 2 - 2f, style = Stroke(3f))
        if (selected) drawCircle(ring, this.size.minDimension / 4)
    }
}
