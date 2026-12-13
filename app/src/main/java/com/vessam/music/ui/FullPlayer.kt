package com.vessam.music.ui

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.core.graphics.get
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vessam.music.appearance.PlayerStyle
import com.vessam.music.appearance.motionDuration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.vessam.music.MusicViewModel
import com.vessam.music.R
import com.vessam.music.Transport
import com.vessam.music.visualizer.PlayerVisualization
import com.vessam.music.visualizer.VisualizerMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PlayerArtwork(val image: ImageBitmap, val tint: Color)

private fun averageArtworkColor(bitmap: Bitmap): Color {
    var red = 0f
    var green = 0f
    var blue = 0f
    var weight = 0f
    for (row in 0 until 12) {
        for (column in 0 until 12) {
            val pixel = Color(bitmap[column * bitmap.width / 12, row * bitmap.height / 12])
            val saturation = maxOf(pixel.red, pixel.green, pixel.blue) - minOf(pixel.red, pixel.green, pixel.blue)
            val sampleWeight = pixel.alpha * (.25f + saturation)
            red += pixel.red * sampleWeight
            green += pixel.green * sampleWeight
            blue += pixel.blue * sampleWeight
            weight += sampleWeight
        }
    }
    return if (weight > 0) Color(red / weight, green / weight, blue / weight) else Color(0xFF80FFE1)
}

@StringRes
internal fun repeatLabel(mode: Int) = when (mode) {
    Player.REPEAT_MODE_ONE -> R.string.repeat_one
    Player.REPEAT_MODE_ALL -> R.string.repeat_all
    else -> R.string.repeat_off
}

@Composable
@OptIn(ExperimentalAnimationApi::class)
internal fun FullPlayer(
    state: Transport,
    favorite: Boolean,
    model: MusicViewModel,
    visible: Boolean,
    artworkMotion: Modifier,
    collapse: () -> Unit,
    openQueue: () -> Unit,
    openVisualizer: () -> Unit,
    openEqualizer: () -> Unit,
    openLyrics: () -> Unit
) {
    val id = state.id ?: return
    val resolver = LocalContext.current.contentResolver
    val art by produceState<PlayerArtwork?>(null, id, state.artwork) {
        value = withContext(Dispatchers.IO) {
            val bitmap = loadCover(resolver, id, state.artwork, 640) ?: return@withContext null
            val readable = if (bitmap.config == Bitmap.Config.HARDWARE)
                bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext null
            else bitmap
            PlayerArtwork(readable.asImageBitmap(), averageArtworkColor(readable))
        }
    }
    val appearance = LocalAppearance.current
    val accent = Accent
    val background = Background
    val panel = Panel
    val compact = appearance.playerStyle == PlayerStyle.COMPACT
    val tint = animateColorAsState(
        if (appearance.artworkColors) art?.tint ?: accent else accent,
        tween(motionDuration(300, appearance.motion)), label = "Artwork palette"
    )
    val feedback = playerHaptic()
    val settings by model.visualizer.collectAsStateWithLifecycle()
    val transition = updateTransition(settings.playerMode, label = "Player visual layout")
    val visualDuration = motionDuration(250, appearance.motion)
    val atmosphereAlpha by transition.animateFloat(transitionSpec = { tween(visualDuration) }, label = "Atmosphere opacity") {
        if (it == PlayerVisualization.ATMOSPHERE) 1f else 0f
    }
    val hasVisuals = transition.currentState != PlayerVisualization.CLASSIC || transition.targetState != PlayerVisualization.CLASSIC
    val feed = rememberVisualizerFeed(visible && hasVisuals, state.audioPlaying, settings.frameRate)
    val visualTint by remember(accent, tint) { derivedStateOf { lerp(accent, tint.value, .65f) } }
    Box(Modifier.fillMaxSize().testTag("full-player")) {
        if (appearance.blur > 0 && appearance.artworkColors && appearance.glow > 0f) {
            Crossfade(art?.image, Modifier.matchParentSize().blur(appearance.blur.dp),
                tween(motionDuration(260, appearance.motion)), label = "Artwork backdrop") { image ->
                if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                    alpha = appearance.glow * .28f)
            }
        }
        Box(Modifier.matchParentSize().drawWithCache {
            val gradient = Brush.radialGradient(listOf(tint.value.copy(alpha = appearance.glow), background),
                center = Offset(size.width / 2, size.height * .18f), radius = size.maxDimension * .78f)
            onDrawBehind { drawRect(gradient) }
        })
        if (transition.currentState == PlayerVisualization.ATMOSPHERE || transition.targetState == PlayerVisualization.ATMOSPHERE) {
            VisualizerCanvas(feed, settings, Modifier.matchParentSize().graphicsLayer { alpha = atmosphereAlpha }
                .testTag("player-atmosphere"), mode = VisualizerMode.PULSE, tint = visualTint, ambient = true)
        }
        PlayerDeck(
            header = { PlayerTopBar(model, settings, collapse) },
            artwork = {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (maxHeight > 0.dp) {
                        val spectrumHeight = (maxHeight * .18f).coerceAtMost(44.dp)
                        val coverLimit = if (compact) 208.dp else 360.dp
                        val availableWidth = maxWidth
                        val availableHeight = maxHeight
                        Box(artworkMotion.fillMaxSize(), contentAlignment = Alignment.Center) {
                            transition.Crossfade(animationSpec = tween(visualDuration)) { layout ->
                                val spectrum = layout == PlayerVisualization.SPECTRUM
                                val coverSize = minOf(coverLimit, availableWidth,
                                    availableHeight - if (spectrum) spectrumHeight else 0.dp)
                                Column(Modifier.width(coverSize).testTag("player-layout-${layout.name}"),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(coverSize), contentAlignment = Alignment.Center) {
                                        when (layout) {
                                            PlayerVisualization.PURE_SOUND -> {
                                                VisualizerCanvas(feed, settings,
                                                    Modifier.fillMaxSize().testTag("player-visual-signal"), tint = visualTint)
                                                if (coverSize >= 96.dp) VisualizerStatus(feed, state.audioPlaying,
                                                    Modifier.padding(Pulse.smallSpace))
                                            }
                                            PlayerVisualization.ORBIT -> {
                                                VisualizerCanvas(feed, settings,
                                                    Modifier.fillMaxSize().testTag("player-visual-signal"),
                                                    mode = VisualizerMode.CIRCLE, tint = visualTint, ringRadius = .35f)
                                                PlayerCover(art?.image, tint, panel, Modifier.fillMaxSize(.68f).clip(CircleShape))
                                            }
                                            else -> PlayerCover(art?.image, tint, panel, Modifier.fillMaxSize().clip(CardShape))
                                        }
                                    }
                                    if (spectrum) {
                                        VisualizerCanvas(feed, settings, Modifier.fillMaxWidth().height(spectrumHeight)
                                            .testTag("player-visual-signal"), mode = VisualizerMode.SPECTRUM, tint = visualTint)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            details = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(state.title, style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (state.trackFailed) stringResource(R.string.file_error)
                            else state.artist.ifBlank { stringResource(R.string.unknown_artist) },
                            color = Muted, style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val label = stringResource(if (favorite) R.string.remove_favorite else R.string.add_favorite)
                    PulseIconButton(label, { feedback(); model.favorite(id) },
                        Modifier.testTag("player-favorite").semantics { selected = favorite }) {
                        PulseIcon(if (favorite) R.drawable.ic_pulse_heart_filled else R.drawable.ic_pulse_heart,
                            tint = if (favorite) Accent else Ink)
                    }
                }
            },
            transport = {
                Column(Modifier.fillMaxWidth().testTag("player-transport"),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (state.duration > 0) PlayerProgress(state, model)
                    Row(Modifier.widthIn(max = 360.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        PulseIconButton(stringResource(R.string.shuffle), { feedback(); model.shuffle() },
                            Modifier.testTag("player-shuffle").semantics { selected = state.shuffle }) {
                            PulseIcon(R.drawable.ic_pulse_shuffle, tint = if (state.shuffle) Accent else Ink)
                        }
                        MediaButton(R.drawable.ic_previous, R.string.previous, state.previous, model::previous)
                        Box(Modifier.size(56.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                            PlaybackToggle(state, model, MaterialTheme.colorScheme.onPrimary)
                        }
                        MediaButton(R.drawable.ic_next, R.string.next, state.next, model::next)
                        PulseIconButton(stringResource(repeatLabel(state.repeat)), { feedback(); model.repeatMode() },
                            Modifier.testTag("player-repeat").semantics { selected = state.repeat != Player.REPEAT_MODE_OFF }) {
                            PulseIcon(if (state.repeat == Player.REPEAT_MODE_ONE) R.drawable.ic_pulse_repeat_one else R.drawable.ic_pulse_repeat,
                                tint = if (state.repeat != Player.REPEAT_MODE_OFF) Accent else Ink)
                        }
                    }
                }
            },
            tools = { PlayerTools(openQueue, openVisualizer, openEqualizer, openLyrics) }
        )
    }
}

@Composable
internal fun PlayerDeck(
    header: @Composable () -> Unit,
    artwork: @Composable () -> Unit,
    details: @Composable () -> Unit,
    transport: @Composable () -> Unit,
    tools: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val viewportHeight = maxHeight
        Layout(
            contents = listOf(header, artwork, details, transport, tools).map { slot -> @Composable { Box { slot() } } },
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Pulse.space)
        ) { (headerSlot, artworkSlot, detailsSlot, transportSlot, toolsSlot), constraints ->
            val loose = constraints.copy(minHeight = 0)
            val top = headerSlot.single().measure(loose)
            val detailsBar = detailsSlot.single().measure(loose)
            val transportBar = transportSlot.single().measure(loose)
            val toolBar = toolsSlot.single().measure(loose)
            val gap = 4.dp.roundToPx()
            val controlsHeight = top.height + detailsBar.height + transportBar.height + toolBar.height + gap * 4
            val mediaHeight = (viewportHeight.roundToPx() - controlsHeight).coerceAtLeast(0)
            val media = artworkSlot.single().measure(Constraints.fixed(constraints.maxWidth, mediaHeight))
            layout(constraints.maxWidth, controlsHeight + mediaHeight) {
                val bars = listOf(top, media, detailsBar, transportBar, toolBar)
                var y = 0
                for (bar in bars) {
                    bar.placeRelative((constraints.maxWidth - bar.width) / 2, y)
                    y += bar.height + gap
                }
            }
        }
    }
}

@Composable
private fun PlayerCover(image: ImageBitmap?, tint: State<Color>, panel: Color, modifier: Modifier) {
    val motion = LocalAppearance.current.motion
    Box(modifier.drawWithCache {
        val gradient = Brush.linearGradient(listOf(tint.value, panel))
        onDrawBehind { drawRect(gradient) }
    }) {
        Crossfade(image, Modifier.fillMaxSize(), tween(motionDuration(240, motion)), label = "Full player cover") { cover ->
            if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("♪", color = Ink, fontSize = 66.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerProgress(state: Transport, model: MusicViewModel) {
    val position by playbackPosition(state, model)
    var drag by remember(state.id) { mutableStateOf<Float?>(null) }
    val shown = (drag?.let { (it * state.duration).toLong() } ?: position).coerceIn(0L, state.duration)
    val label = stringResource(R.string.position)
    Column {
        Slider(value = (shown.toFloat() / state.duration).coerceIn(0f, 1f),
            onValueChange = { drag = it }, onValueChangeFinished = {
                drag?.let { model.seek((it * state.duration).toLong()) }
                drag = null
            }, modifier = Modifier.fillMaxWidth().heightIn(min = Pulse.touchTarget).testTag("player-seek")
                .semantics { contentDescription = label },
            thumb = { Box(Modifier.size(12.dp).clip(CircleShape).background(Accent)) },
            track = { slider ->
                val accent = Accent
                val inactive = Muted.copy(alpha = .30f)
                Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                    val corner = CornerRadius(size.height / 2)
                    drawRoundRect(inactive, cornerRadius = corner)
                    val progress = size.width * slider.value.coerceIn(0f, 1f)
                    val start = if (layoutDirection == LayoutDirection.Rtl) size.width - progress else 0f
                    drawRoundRect(accent, topLeft = Offset(start, 0f), size = Size(progress, size.height), cornerRadius = corner)
                }
            })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val elapsed = playbackTime(shown)
            val remaining = playbackTime(state.duration - shown)
            val elapsedLabel = stringResource(R.string.time_elapsed_description, elapsed)
            val remainingLabel = stringResource(R.string.time_remaining_description, remaining)
            Text(elapsed, Modifier.semantics { contentDescription = elapsedLabel },
                color = Muted, style = MaterialTheme.typography.labelMedium)
            Text("−$remaining", Modifier.semantics { contentDescription = remainingLabel },
                color = Muted, style = MaterialTheme.typography.labelMedium)
        }
    }
}

internal fun playbackTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    val tail = (seconds % 60).toString().padStart(2, '0')
    if (seconds < 3600) return "${seconds / 60}:$tail"
    val minutes = (seconds / 60 % 60).toString().padStart(2, '0')
    return "${seconds / 3600}:$minutes:$tail"
}
