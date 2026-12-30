package com.fenrir.manager.ui.components

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.fenrir.manager.data.model.InstallState
import com.fenrir.manager.data.model.ThemeSettings
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.data.model.WallpaperStyle
import com.fenrir.manager.ui.theme.FenrirThemeDefaults
import java.io.File

@Composable
fun NordicBackgroundLayer(
    settings: ThemeSettings,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        when (settings.wallpaperStyle) {
            WallpaperStyle.PURE_DARK -> Unit
            WallpaperStyle.CUSTOM_IMAGE -> {
                val file = File(settings.customWallpaperPath)
                if (settings.customWallpaperPath.isNotBlank() && file.exists()) {
                    AsyncImage(
                        model = Uri.fromFile(file),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.background.copy(alpha = settings.wallpaperDimAlpha.coerceIn(0.25f, 0.96f)))
                    )
                }
            }
            WallpaperStyle.NORDIC_LATTICE -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 64.dp.toPx()
                    val strokeColor = palette.accent.copy(alpha = 0.045f)
                    var y = -step
                    while (y < size.height + step) {
                        var x = -step
                        while (x < size.width + step) {
                            val cx = x + step / 2f
                            val cy = y + step / 2f
                            val path = Path().apply {
                                moveTo(cx, cy - step / 2f)
                                lineTo(cx + step / 2f, cy)
                                lineTo(cx, cy + step / 2f)
                                lineTo(cx - step / 2f, cy)
                                close()
                            }
                            drawPath(path, color = strokeColor, style = Stroke(width = 1f))
                            x += step
                        }
                        y += step
                    }
                    // Top subtle ambient vignette
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                palette.accent.copy(alpha = 0.06f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.35f)
                            )
                        )
                    )
                }
            }
            WallpaperStyle.WOLF_CREST -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FenrirWolfLogo(
                        size = 290.dp,
                        tint = palette.accent.copy(alpha = 0.055f),
                        frameTint = palette.accent.copy(alpha = 0.04f)
                    )
                }
            }
            WallpaperStyle.AURORA_MIST -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accent.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(size.width * 0.15f, size.height * 0.08f),
                            radius = size.width * 0.9f
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accent.copy(alpha = 0.07f), Color.Transparent),
                            center = Offset(size.width * 0.9f, size.height * 0.85f),
                            radius = size.width * 0.7f
                        )
                    )
                }
            }
            WallpaperStyle.RUNE_SCATTER -> {
                val runes = listOf("ᚠ", "ᚢ", "ᚦ", "ᚨ", "ᚱ", "ᚲ", "ᚹ", "ᚺ", "ᛉ", "ᛏ", "ᛟ", "ᛞ")
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 24.dp),
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    for (rowIdx in 0..8) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            for (colIdx in 0..4) {
                                Text(
                                    text = runes[(rowIdx * 5 + colIdx) % runes.size],
                                    color = palette.accent.copy(alpha = if ((rowIdx + colIdx) % 2 == 0) 0.055f else 0.03f),
                                    fontSize = 24.sp
                                )
                            }
                        }
                    }
                }
            }
        }
        content()
    }
}

@Composable
fun FenrirWolfLogo(
    size: Dp = 36.dp,
    tint: Color = FenrirThemeDefaults.palette.accent,
    frameTint: Color = FenrirThemeDefaults.palette.border,
    innerCutColor: Color = FenrirThemeDefaults.palette.background
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        // Diamond rune frame
        val frame = Path().apply {
            moveTo(w * 0.50f, h * 0.06f)
            lineTo(w * 0.94f, h * 0.50f)
            lineTo(w * 0.50f, h * 0.94f)
            lineTo(w * 0.06f, h * 0.50f)
            close()
        }
        drawPath(frame, color = frameTint, style = Stroke(width = w * 0.025f))

        // Geometric wolf silhouette
        val wolf = Path().apply {
            moveTo(w * 0.25f, h * 0.22f)
            lineTo(w * 0.37f, h * 0.38f)
            lineTo(w * 0.50f, h * 0.32f)
            lineTo(w * 0.63f, h * 0.38f)
            lineTo(w * 0.75f, h * 0.22f)
            lineTo(w * 0.71f, h * 0.50f)
            lineTo(w * 0.62f, h * 0.67f)
            lineTo(w * 0.50f, h * 0.82f)
            lineTo(w * 0.38f, h * 0.67f)
            lineTo(w * 0.29f, h * 0.50f)
            close()
        }
        drawPath(wolf, color = tint)

        // Forehead chisel
        val chisel = Path().apply {
            moveTo(w * 0.50f, h * 0.34f)
            lineTo(w * 0.58f, h * 0.45f)
            lineTo(w * 0.50f, h * 0.56f)
            lineTo(w * 0.42f, h * 0.45f)
            close()
        }
        drawPath(chisel, color = innerCutColor)

        // Snout diamond
        val snout = Path().apply {
            moveTo(w * 0.50f, h * 0.60f)
            lineTo(w * 0.57f, h * 0.69f)
            lineTo(w * 0.50f, h * 0.77f)
            lineTo(w * 0.43f, h * 0.69f)
            close()
        }
        drawPath(snout, color = innerCutColor)

        // Sharp eyes
        val leftEye = Path().apply {
            moveTo(w * 0.33f, h * 0.49f)
            lineTo(w * 0.43f, h * 0.53f)
            lineTo(w * 0.36f, h * 0.55f)
            close()
        }
        val rightEye = Path().apply {
            moveTo(w * 0.67f, h * 0.49f)
            lineTo(w * 0.57f, h * 0.53f)
            lineTo(w * 0.64f, h * 0.55f)
            close()
        }
        drawPath(leftEye, color = innerCutColor)
        drawPath(rightEye, color = innerCutColor)
    }
}

@Composable
fun RuneDivider(
    modifier: Modifier = Modifier,
    runeText: String = "ᛟ"
) {
    val palette = FenrirThemeDefaults.palette
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, palette.border, palette.accent.copy(alpha = 0.35f))
                    )
                )
        )
        if (palette.showRunes) {
            Text(
                text = runeText,
                color = palette.accent.copy(alpha = 0.55f),
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(palette.accent.copy(alpha = 0.35f), palette.border, Color.Transparent)
                    )
                )
        )
    }
}

@Composable
fun NordicCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    borderColor: Color = FenrirThemeDefaults.palette.border,
    containerColor: Color = FenrirThemeDefaults.palette.card.copy(alpha = 0.94f),
    contentPadding: PaddingValues = PaddingValues(
        horizontal = if (FenrirThemeDefaults.palette.compactCards) 12.dp else 16.dp,
        vertical = if (FenrirThemeDefaults.palette.compactCards) 10.dp else 14.dp
    ),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun SectionHeader(
    title: String,
    rune: String = "ᚠ",
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val palette = FenrirThemeDefaults.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (palette.showRunes) {
                Text(
                    text = rune,
                    color = palette.accent.copy(alpha = 0.7f),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = palette.textPrimary,
                letterSpacing = 1.4.sp
            )
        }
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = palette.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.40f), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun InstallStateBadge(state: InstallState) {
    val palette = FenrirThemeDefaults.palette
    when (state) {
        InstallState.UPDATE_AVAILABLE -> StatusPill("UPDATE", palette.warning)
        InstallState.INSTALLED_UP_TO_DATE -> StatusPill("INSTALLED", palette.success)
        InstallState.INSTALLED_NEWER -> StatusPill("NEWER", palette.accent)
        InstallState.NOT_INSTALLED -> StatusPill("IN VAULT", palette.textMuted)
    }
}

@Composable
fun AppIconView(
    app: VaultApp,
    size: Dp = 52.dp,
    cornerRadius: Dp = 14.dp
) {
    val palette = FenrirThemeDefaults.palette
    val localFile = app.localIconPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
    val model: Any? = localFile ?: app.iconUrl.takeIf { it.isNotBlank() }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    listOf(palette.surface, palette.cardElevated)
                )
            )
            .border(1.dp, palette.border, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = app.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = app.name.take(1).uppercase().ifBlank { "ᚠ" },
                color = palette.accent,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.42f).sp
            )
        }
    }
}

@Composable
fun PrimaryRunicButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = FenrirThemeDefaults.palette.accent,
    contentColor: Color = Color(0xFF0A0D12)
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = FenrirThemeDefaults.palette.border,
            disabledContentColor = FenrirThemeDefaults.palette.textMuted
        )
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            letterSpacing = 1.0.sp,
            color = if (enabled) contentColor else FenrirThemeDefaults.palette.textMuted
        )
    }
}

@Composable
fun SecondaryRunicButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    borderColor: Color = FenrirThemeDefaults.palette.border,
    contentColor: Color = FenrirThemeDefaults.palette.textPrimary
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(46.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun RunicProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    indeterminate: Boolean = false
) {
    val palette = FenrirThemeDefaults.palette
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(180),
        label = "progress"
    )
    if (indeterminate) {
        LinearProgressIndicator(
            modifier = modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(99.dp)),
            color = palette.accent,
            trackColor = palette.surface
        )
    } else {
        LinearProgressIndicator(
            progress = { animated },
            modifier = modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(99.dp)),
            color = palette.accent,
            trackColor = palette.surface
        )
    }
}

@Composable
fun EmptyVaultView(
    title: String,
    message: String,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = FenrirThemeDefaults.palette
    NordicCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FenrirWolfLogo(size = 56.dp, tint = palette.accent.copy(alpha = 0.8f))
            Spacer(Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Spacer(Modifier.height(18.dp))
                PrimaryRunicButton(
                    text = primaryActionLabel,
                    onClick = onPrimaryAction,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                Spacer(Modifier.height(10.dp))
                SecondaryRunicButton(
                    text = secondaryActionLabel,
                    onClick = onSecondaryAction,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun FullscreenScreenshotViewer(
    imageModel: Any,
    onDismiss: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss)
        ) {
            AsyncImage(
                model = imageModel,
                contentDescription = "Screenshot",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 40.dp, end = 16.dp)
                    .clip(CircleShape)
                    .background(palette.surface.copy(alpha = 0.85f))
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textPrimary)
            }
        }
    }
}

@Composable
fun SmallRuneGlyph(glyph: String, color: Color = FenrirThemeDefaults.palette.accent) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.1f)
            lineTo(w * 0.5f, h * 0.9f)
            moveTo(w * 0.5f, h * 0.25f)
            lineTo(w * 0.85f, h * 0.08f)
            moveTo(w * 0.5f, h * 0.52f)
            lineTo(w * 0.82f, h * 0.35f)
        }
        if (glyph.isNotEmpty()) {
            drawPath(
                path,
                color = color,
                style = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
