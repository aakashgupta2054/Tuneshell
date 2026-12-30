package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.MusicPlatform
import com.example.model.TrackInfo
import com.example.ui.theme.SpotifyGreen
import com.example.ui.theme.SpotifyGreenContainer

/**
 * Compact visual layout rendered when TuneShell enters system Picture-in-Picture mode,
 * pairing live artwork and track info with Android PiP RemoteAction playback controls.
 */
@Composable
fun PipPlayerOverlay(
    track: TrackInfo,
    activePlatform: MusicPlatform = MusicPlatform.YOUTUBE_MUSIC,
    modifier: Modifier = Modifier,
) {
    val isSpotify = activePlatform == MusicPlatform.SPOTIFY
    val startContainer = if (isSpotify) SpotifyGreenContainer else MaterialTheme.colorScheme.primaryContainer
    val barAccent = if (isSpotify) SpotifyGreen else MaterialTheme.colorScheme.secondary
    val progressStart = if (isSpotify) SpotifyGreen else MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(
                        startContainer.copy(alpha = 0.65f),
                        MaterialTheme.colorScheme.surfaceContainerLowest,
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                    ),
                ),
            ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = track.artworkUrl.ifBlank { null },
                    contentDescription = stringResource(R.string.cd_album_art),
                    placeholder = painterResource(R.drawable.art_default_album_1797673573131),
                    error = painterResource(R.drawable.art_default_album_1797673573131),
                    fallback = painterResource(R.drawable.art_default_album_1797673573131),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = track.title.ifBlank { activePlatform.displayName },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.artist.ifBlank { stringResource(R.string.app_name) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    EqualizerBars(
                        isPlaying = track.isPlaying,
                        barCount = 4,
                        activeColor = barAccent,
                        modifier = Modifier.size(width = 24.dp, height = 10.dp),
                    )
                }
            }

            // Bottom progress strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(track.progressFraction.coerceAtLeast(if (track.isPlaying) 0.04f else 0f))
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    progressStart,
                                    MaterialTheme.colorScheme.secondary,
                                ),
                            ),
                        ),
                )
            }
        }
    }
}
