package com.papiroscan.app.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.papiroscan.app.R
import com.papiroscan.app.core.settings.IconPreviewShape

@Composable
fun PapiroBrandLogo(
    darkTheme: Boolean,
    shape: IconPreviewShape = IconPreviewShape.ROUNDED_SQUARE,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val clipShape = when (shape) {
        IconPreviewShape.CIRCLE -> CircleShape
        IconPreviewShape.ROUNDED_SQUARE -> RoundedCornerShape(percent = 24)
        IconPreviewShape.TEARDROP -> RoundedCornerShape(
            topStartPercent = 50,
            topEndPercent = 50,
            bottomStartPercent = 50,
            bottomEndPercent = 12
        )
    }

    val borderColor = if (darkTheme) Color(0xFFE9C46A).copy(alpha = 0.55f) else Color(0xFF0F172A).copy(alpha = 0.14f)

    // Mismo dibujo que el ícono del lanzador (fondo + papiro), para que la marca sea idéntica en todas
    // partes. Un ícono adaptable muestra solo los 72 dp centrales de sus 108: de ahí la escala 1,5.
    Box(
        modifier = modifier
            .size(size)
            .clip(clipShape)
            .border(width = if (darkTheme) 1.6.dp else 1.dp, color = borderColor, shape = clipShape)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = 1.5f, scaleY = 1.5f)
        )
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "PapiroScan",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = 1.5f, scaleY = 1.5f)
        )
    }
}
