package com.mangaflow.app.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mangaflow.app.core.designsystem.theme.CoverGradients

/**
 * Stylized editorial book-cover surface that renders generated local cover thumbnails via Coil
 * when [coverUri] is available, while seamlessly providing a crisp vector/gradient fallback.
 */
@Composable
fun MangaCoverArt(
    title: String,
    paletteIndex: Int,
    modifier: Modifier = Modifier,
    coverUri: String? = null,
    formatLabel: String? = null,
    shape: Shape = MaterialTheme.shapes.medium
) {
    val (topColor, bottomColor) = CoverGradients[paletteIndex.mod(CoverGradients.size)]
    val monogram = title
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "MF" }

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(topColor, bottomColor),
                    start = Offset.Zero,
                    end = Offset(300f, 500f)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = Offset(x = 7.dp.toPx(), y = 0f),
                end = Offset(x = 7.dp.toPx(), y = size.height),
                strokeWidth = 1.5.dp.toPx()
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = size.minDimension * 0.48f,
                center = Offset(x = size.width * 0.85f, y = size.height * 0.2f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.04f),
                radius = size.minDimension * 0.32f,
                center = Offset(x = size.width * 0.2f, y = size.height * 0.82f)
            )
        }

        Text(
            text = monogram,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold
            ),
            color = Color.White.copy(alpha = 0.28f),
            modifier = Modifier.align(Alignment.Center)
        )

        if (!coverUri.isNullOrBlank()) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val imageRequest = androidx.compose.runtime.remember(context, coverUri) {
                coil.request.ImageRequest.Builder(context)
                    .data(coverUri)
                    .size(coil.size.Size(360, 540))
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (!formatLabel.isNullOrBlank()) {
            Surface(
                color = Color.Black.copy(alpha = 0.54f),
                shape = MaterialTheme.shapes.extraSmall,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            ) {
                Text(
                    text = formatLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        letterSpacing = 0.3.sp
                    ),
                    maxLines = 1,
                    softWrap = false,
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
    }
}
