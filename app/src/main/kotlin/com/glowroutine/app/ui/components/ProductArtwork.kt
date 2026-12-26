package com.glowroutine.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glowroutine.app.data.model.ProductArtType

@Composable
fun ProductThumbnail(
    artType: ProductArtType,
    size: Dp = 42.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFF8F6FA)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size * 0.8f)) {
            val w = this.size.width
            val h = this.size.height
            when (artType) {
                ProductArtType.WATER_RINSE -> {
                    val path = Path().apply {
                        moveTo(w * 0.5f, h * 0.12f)
                        cubicTo(w * 0.82f, h * 0.52f, w * 0.82f, h * 0.86f, w * 0.5f, h * 0.88f)
                        cubicTo(w * 0.18f, h * 0.86f, w * 0.18f, h * 0.52f, w * 0.5f, h * 0.12f)
                        close()
                    }
                    drawPath(path, Color(0xFF5FB4E5))
                    drawCircle(
                        color = Color.White.copy(alpha = 0.6f),
                        radius = w * 0.08f,
                        center = Offset(w * 0.40f, h * 0.60f),
                    )
                }

                ProductArtType.BIODERMA_CLEANSER -> {
                    // Pink Bioderma bottle with pump
                    drawRect(Color(0xFFE36B88), Offset(w * 0.44f, h * 0.08f), Size(w * 0.12f, h * 0.14f))
                    drawRoundRect(
                        color = Color(0xFFE36B88),
                        topLeft = Offset(w * 0.36f, h * 0.06f),
                        size = Size(w * 0.34f, h * 0.07f),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                    drawRoundRect(
                        color = Color(0xFFFCE4EC),
                        topLeft = Offset(w * 0.27f, h * 0.22f),
                        size = Size(w * 0.46f, h * 0.70f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                    drawRoundRect(
                        color = Color(0xFFEC7A96),
                        topLeft = Offset(w * 0.33f, h * 0.38f),
                        size = Size(w * 0.34f, h * 0.28f),
                        cornerRadius = CornerRadius(5f, 5f),
                    )
                }

                ProductArtType.COSRX_ESSENCE -> {
                    // Minimalist COSRX clear bottle with black pump
                    drawRoundRect(
                        color = Color(0xFF222222),
                        topLeft = Offset(w * 0.38f, h * 0.08f),
                        size = Size(w * 0.24f, h * 0.16f),
                        cornerRadius = CornerRadius(5f, 5f),
                    )
                    drawRoundRect(
                        color = Color(0xFFEDEAE4),
                        topLeft = Offset(w * 0.28f, h * 0.24f),
                        size = Size(w * 0.44f, h * 0.68f),
                        cornerRadius = CornerRadius(10f, 10f),
                    )
                    drawRoundRect(
                        color = Color(0xFFFFFFFF),
                        topLeft = Offset(w * 0.33f, h * 0.36f),
                        size = Size(w * 0.34f, h * 0.40f),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                    drawRect(Color(0xFFC98B2E), Offset(w * 0.36f, h * 0.44f), Size(w * 0.28f, h * 0.08f))
                }

                ProductArtType.ILLIYOON_CREAM -> {
                    // Clean white & classic blue CeraVe Moisturising Cream tub
                    drawRoundRect(
                        color = Color(0xFF0072B8),
                        topLeft = Offset(w * 0.16f, h * 0.22f),
                        size = Size(w * 0.68f, h * 0.14f),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                    drawRoundRect(
                        color = Color(0xFFFDFDFD),
                        topLeft = Offset(w * 0.18f, h * 0.34f),
                        size = Size(w * 0.64f, h * 0.48f),
                        cornerRadius = CornerRadius(10f, 10f),
                    )
                    drawRect(Color(0xFF0072B8), Offset(w * 0.26f, h * 0.46f), Size(w * 0.48f, h * 0.11f))
                    drawRect(Color(0xFF93C5FD), Offset(w * 0.26f, h * 0.62f), Size(w * 0.34f, h * 0.06f))
                }

                ProductArtType.MINIMALIST_SPF -> {
                    // Minimalist matte white & black tube
                    drawRoundRect(
                        color = Color(0xFFF4F4F5),
                        topLeft = Offset(w * 0.26f, h * 0.10f),
                        size = Size(w * 0.48f, h * 0.64f),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                    drawRoundRect(
                        color = Color(0xFF18181B),
                        topLeft = Offset(w * 0.34f, h * 0.74f),
                        size = Size(w * 0.32f, h * 0.16f),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                    drawRect(Color(0xFF18181B), Offset(w * 0.34f, h * 0.24f), Size(w * 0.32f, h * 0.08f))
                    drawRect(Color(0xFF71717A), Offset(w * 0.34f, h * 0.38f), Size(w * 0.22f, h * 0.05f))
                }
            }
        }
    }
}
