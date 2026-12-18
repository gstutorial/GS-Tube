package com.utube.mobile.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utube.mobile.R

@Composable
fun YouTubeWordmark(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_gs_tube_badge),
            contentDescription = "GS Tube",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .width(34.dp)
                .height(24.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        androidx.compose.foundation.layout.Column {
            Text(
                text = "GS Tube",
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Built By Gobind sharma",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Custom YouTube Shorts S-loop icon matching modern YouTube bottom navigation.
 */
@Composable
fun ShortsNavIcon(
    filled: Boolean,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cutout = if (tint.red > 0.5f) Color(0xFF0F0F0F) else Color.White

        val loopPath = Path().apply {
            moveTo(w * 0.64f, h * 0.14f)
            lineTo(w * 0.28f, h * 0.34f)
            cubicTo(w * 0.16f, h * 0.41f, w * 0.18f, h * 0.58f, w * 0.30f, h * 0.62f)
            lineTo(w * 0.42f, h * 0.66f)
            lineTo(w * 0.28f, h * 0.74f)
            cubicTo(w * 0.16f, h * 0.81f, w * 0.24f, h * 0.96f, w * 0.38f, h * 0.89f)
            lineTo(w * 0.74f, h * 0.69f)
            cubicTo(w * 0.86f, h * 0.62f, w * 0.84f, h * 0.45f, w * 0.72f, h * 0.41f)
            lineTo(w * 0.60f, h * 0.37f)
            lineTo(w * 0.74f, h * 0.29f)
            cubicTo(w * 0.84f, h * 0.22f, w * 0.76f, h * 0.08f, w * 0.64f, h * 0.14f)
            close()
        }

        if (filled) {
            drawPath(path = loopPath, color = tint)
            val tri = Path().apply {
                moveTo(w * 0.44f, h * 0.40f)
                lineTo(w * 0.64f, h * 0.52f)
                lineTo(w * 0.44f, h * 0.64f)
                close()
            }
            drawPath(path = tri, color = cutout)
        } else {
            drawPath(path = loopPath, color = tint, style = stroke)
            val tri = Path().apply {
                moveTo(w * 0.45f, h * 0.42f)
                lineTo(w * 0.63f, h * 0.52f)
                lineTo(w * 0.45f, h * 0.62f)
                close()
            }
            drawPath(path = tri, color = tint)
        }
    }
}

/**
 * Custom YouTube Subscriptions stacked-play icon.
 */
@Composable
fun SubscriptionsNavIcon(
    filled: Boolean,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cutout = if (tint.red > 0.5f) Color(0xFF0F0F0F) else Color.White

        // Top stacked lines
        drawLine(tint, Offset(w * 0.25f, h * 0.14f), Offset(w * 0.75f, h * 0.14f), strokeWidth = w * 0.075f, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.16f, h * 0.26f), Offset(w * 0.84f, h * 0.26f), strokeWidth = w * 0.075f, cap = StrokeCap.Round)

        val topLeft = Offset(w * 0.10f, h * 0.37f)
        val rectSize = Size(w * 0.80f, h * 0.50f)
        if (filled) {
            drawRoundRect(
                color = tint,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )
            val tri = Path().apply {
                moveTo(w * 0.42f, h * 0.50f)
                lineTo(w * 0.63f, h * 0.62f)
                lineTo(w * 0.42f, h * 0.74f)
                close()
            }
            drawPath(tri, color = cutout)
        } else {
            drawRoundRect(
                color = tint,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                style = stroke
            )
            val tri = Path().apply {
                moveTo(w * 0.43f, h * 0.51f)
                lineTo(w * 0.62f, h * 0.62f)
                lineTo(w * 0.43f, h * 0.73f)
                close()
            }
            drawPath(tri, color = tint)
        }
    }
}
