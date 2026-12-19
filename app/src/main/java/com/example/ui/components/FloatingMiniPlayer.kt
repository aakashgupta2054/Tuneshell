package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignCenter
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.TrackInfo
import kotlin.math.roundToInt

@Composable
fun FloatingMiniPlayer(
    track: TrackInfo,
    isFloating: Boolean,
    adSkippedFlash: Boolean,
    containerWidthPx: Float,
    containerHeightPx: Float,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onExpand: () -> Unit,
    onToggleFloating: () -> Unit,
    onEnterPip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val maxDragUpPx = remember(containerHeightPx, density) {
        (containerHeightPx - with(density) { 180.dp.toPx() }).coerceAtLeast(0f)
    }
    val maxHorizontalPx = remember(containerWidthPx, density) {
        with(density) { 16.dp.toPx() }
    }

    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val cardShape = if (isFloating) RoundedCornerShape(22.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val outerPadding = if (isFloating) 12.dp else 0.dp

    Box(
        modifier = modifier
            .then(
                if (isFloating) {
                    Modifier.offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = outerPadding, vertical = if (isFloating) 10.dp else 0.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .then(
                if (isFloating) {
                    Modifier
                        .shadow(
                            elevation = 18.dp,
                            shape = cardShape,
                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        )
                        .pointerInput(maxDragUpPx, maxHorizontalPx) {
                            detectDragGestures(
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    offsetX = (offsetX + dragAmount.x).coerceIn(-maxHorizontalPx, maxHorizontalPx)
                                    offsetY = (offsetY + dragAmount.y).coerceIn(-maxDragUpPx, 0f)
                                },
                            )
                        }
                } else {
                    Modifier
                },
            ),
    ) {
        Surface(
            shape = cardShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isFloating) 0.94f else 0.98f),
            border = BorderStroke(
                width = 1.dp,
                color = if (adSkippedFlash) {
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = if (isFloating) 0.85f else 0.55f)
                },
            ),
            tonalElevation = if (isFloating) 8.dp else 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .clickable(onClick = onExpand)
                .testTag("floating_mini_player"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Top slim playback progress rail
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(track.progressFraction.coerceAtLeast(if (track.isPlaying) 0.02f else 0f))
                            .height(3.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary,
                                    ),
                                ),
                            ),
                    )
                }

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val showFullControls = maxWidth >= 380.dp
                    val showDragHandle = isFloating && maxWidth >= 360.dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showDragHandle) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .size(18.dp),
                            )
                        }

                    // Album artwork with subtle playing indicator badge
                    Box(modifier = Modifier.size(46.dp)) {
                        AsyncImage(
                            model = track.artworkUrl.ifBlank { null },
                            contentDescription = stringResource(R.string.cd_album_art),
                            placeholder = painterResource(R.drawable.art_default_album_1797673573131),
                            error = painterResource(R.drawable.art_default_album_1797673573131),
                            fallback = painterResource(R.drawable.art_default_album_1797673573131),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                        if (track.isPlaying) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                EqualizerBars(
                                    isPlaying = true,
                                    barCount = 3,
                                    activeColor = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(width = 10.dp, height = 9.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    // Title & Artist
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        AnimatedVisibility(
                            visible = adSkippedFlash,
                            enter = fadeIn(spring(stiffness = Spring.StiffnessMedium)),
                            exit = fadeOut(),
                        ) {
                            Text(
                                text = stringResource(R.string.ad_skipped_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = track.title.ifBlank { stringResource(R.string.player_idle_title) },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.artist.ifBlank { stringResource(R.string.player_idle_subtitle) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                        // Compact transport controls (every IconButton keeps full 48dp touch target)
                        if (showFullControls) {
                            IconButton(
                                onClick = onPrevious,
                                modifier = Modifier.testTag("mini_prev_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipPrevious,
                                    contentDescription = stringResource(R.string.cd_previous),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.testTag("mini_play_pause_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (track.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (track.isPlaying) R.string.cd_pause else R.string.cd_play,
                                ),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.testTag("mini_next_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.cd_next),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = {
                            if (isFloating) {
                                offsetX = 0f
                                offsetY = 0f
                            }
                            onToggleFloating()
                        },
                        modifier = Modifier.testTag("mini_toggle_float_button"),
                    ) {
                        Icon(
                            imageVector = if (isFloating) {
                                Icons.Rounded.VerticalAlignBottom
                            } else {
                                Icons.Rounded.VerticalAlignCenter
                            },
                            contentDescription = stringResource(R.string.cd_toggle_float),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                }
            }
        }
    }
}
