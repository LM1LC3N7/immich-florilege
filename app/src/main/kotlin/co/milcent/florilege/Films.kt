package co.milcent.florilege

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Raster
import co.milcent.florilege.immich.Film
import co.milcent.florilege.immich.FilmPictures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.concurrent.thread

/** The way to the videos of Immich; null for one that cannot be opened. */
class Films(
    val open: (id: String) -> Film?,
)

/** What the player of Android reads. */
private class FilmSource(
    private val film: Film,
) : MediaDataSource() {
    override fun readAt(
        position: Long,
        buffer: ByteArray,
        offset: Int,
        size: Int,
    ) = film.read(position, buffer, offset, size)

    override fun getSize() = film.size

    override fun close() = Unit
}

/** A few pictures of a video, for [co.milcent.florilege.immich.FilmReader]: only the pieces that hold them are read. */
class FilmStills(
    private val film: Film,
) : FilmPictures {
    private val media = MediaMetadataRetriever()

    /** Android only says that it failed: a lost network must not pass for a video that cannot be read. */
    private var lost: IOException? = null
    private val source =
        object : MediaDataSource() {
            override fun readAt(
                position: Long,
                buffer: ByteArray,
                offset: Int,
                size: Int,
            ) = watched { film.read(position, buffer, offset, size) }

            override fun getSize() = watched { film.size }

            override fun close() = Unit
        }
    private val isOpen by lazy { asked { media.setDataSource(source) } != null }

    private fun <T> watched(read: () -> T): T =
        try {
            read()
        } catch (e: IOException) {
            lost = e
            throw e
        }

    /** Null when Android cannot read it. */
    private fun <T> asked(call: () -> T): T? {
        val answer =
            try {
                call()
            } catch (_: RuntimeException) {
                null
            }
        lost?.let {
            lost = null
            if (answer == null) throw it
        }
        return answer
    }

    /** Not the nearest easy one: two versions of a video have theirs at other times. */
    override fun at(time: Long): Raster? {
        if (!isOpen) return null
        return asked {
            media.getScaledFrameAtTime(time * 1_000, MediaMetadataRetriever.OPTION_CLOSEST, STILL, STILL)
        }?.let(::pixels)
    }

    override fun close() {
        film.close()
        media.release()
    }

    private companion object {
        /** As wide as the thumbnails of Immich, and more than the engine looks at. */
        const val STILL = 320
    }
}

/** Plays one video, then is thrown away. */
private class FilmPlayer(
    context: Context,
    private val film: Film,
) {
    var isReady by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var hasFailed by mutableStateOf(false)
        private set

    /** The first picture is there. */
    var isSeen by mutableStateOf(false)
        private set
    var ratio by mutableFloatStateOf(0f)
        private set
    var length by mutableIntStateOf(0)
        private set
    private val media = MediaPlayer()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sound =
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build()

    /** The music of another app rests meanwhile, and a call stops the video. */
    private val focus =
        AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(sound)
            .setOnAudioFocusChangeListener { if (it < 0) pause() }
            .build()
    private var isReleased = false

    init {
        media.setAudioAttributes(sound)
        media.setOnVideoSizeChangedListener { _, width, height ->
            if (width > 0 && height > 0) ratio = width.toFloat() / height
        }
        media.setOnPreparedListener {
            length = it.duration.coerceAtLeast(0)
            isReady = true
            play()
        }
        media.setOnInfoListener { _, what, _ ->
            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) isSeen = true
            false
        }
        media.setOnCompletionListener { rest() }
        media.setOnErrorListener { _, _, _ ->
            fail()
            true
        }
    }

    suspend fun open() {
        try {
            withContext(Dispatchers.IO) { media.setDataSource(FilmSource(film)) }
            if (!isReleased) media.prepareAsync()
        } catch (_: IOException) {
            fail()
        } catch (_: IllegalStateException) {
            // Closed in the meantime.
        }
    }

    fun show(surface: Surface?) {
        if (!isReleased) media.setSurface(surface)
    }

    fun play() {
        if (!isReady || hasFailed || isReleased) return
        audio.requestAudioFocus(focus)
        media.start()
        isPlaying = true
    }

    fun pause() {
        if (!isPlaying || isReleased) return
        media.pause()
        rest()
    }

    private fun rest() {
        isPlaying = false
        audio.abandonAudioFocusRequest(focus)
    }

    private fun fail() {
        hasFailed = true
        rest()
    }

    val position: Int get() = if (isReady && !hasFailed && !isReleased) media.currentPosition else 0

    fun seek(to: Int) {
        if (isReady && !hasFailed && !isReleased) media.seekTo(to.toLong(), MediaPlayer.SEEK_CLOSEST_SYNC)
    }

    fun release() {
        isReleased = true
        if (isPlaying) rest()
        // It waits for what is being read, which must not hold the screen.
        thread {
            film.close()
            media.release()
        }
    }
}

/** A video among the photos of the full screen: it plays as soon as it is the one on screen. */
@Composable
internal fun FilmPage(
    photo: Photo,
    number: Int,
    isShown: Boolean,
    films: Films?,
    picture: suspend (String, Boolean) -> Bitmap?,
) {
    val name = stringResource(R.string.film_name, number)
    Box(Modifier.fillMaxSize().semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
        val film = remember(photo.id, isShown) { if (isShown) films?.open(photo.id) else null }
        if (film == null) {
            Photo(photo.id, true, picture, ContentScale.Fit)
            // The next one, while the finger slides.
            if (isShown) FilmTrouble()
        } else {
            FilmShow(photo, film, picture)
        }
    }
}

@Composable
private fun FilmShow(
    photo: Photo,
    film: Film,
    picture: suspend (String, Boolean) -> Bitmap?,
) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val context = LocalContext.current
    val player = remember(film) { FilmPlayer(context, film) }
    LaunchedEffect(player) { player.open() }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleStartEffect(player) { onStopOrDispose { player.pause() } }
    if (player.ratio > 0f) {
        AndroidView(
            { TextureView(it).apply { surfaceTextureListener = Screen(player) } },
            Modifier.aspectRatio(player.ratio),
            update = { it.keepScreenOn = player.isPlaying },
        )
    }
    if (!player.isSeen) Photo(photo.id, true, picture, ContentScale.Fit)
    if (player.hasFailed) {
        FilmTrouble()
        return@Box
    }
    val action = stringResource(if (player.isPlaying) R.string.film_pause else R.string.film_play)
    Box(
        Modifier.fillMaxSize().clickable(player.isReady, action, Role.Button) {
            if (player.isPlaying) player.pause() else player.play()
        },
        contentAlignment = Alignment.Center,
    ) {
        if (!player.isReady) {
            CircularProgressIndicator()
        } else if (!player.isPlaying) {
            val colors = MaterialTheme.colorScheme
            Box(Modifier.size(80.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_play), action, Modifier.size(48.dp), tint = colors.onSurface)
            }
        }
    }
    if (player.isReady && player.length > 0) Timeline(player, Modifier.align(Alignment.BottomCenter))
}

/** Where the video is, and the way to another moment of it. */
@Composable
private fun Timeline(
    player: FilmPlayer,
    modifier: Modifier,
) {
    val length = player.length
    val slider = remember(player) { SliderState() }
    LaunchedEffect(player, player.isPlaying) {
        do {
            if (!slider.isDragging) slider.value = player.position / length.toFloat()
            delay(TICK)
        } while (player.isPlaying)
    }
    val colors = MaterialTheme.colorScheme
    val name = stringResource(R.string.film_place)
    Row(
        modifier
            .padding(12.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.surface)
            .padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton({ if (player.isPlaying) player.pause() else player.play() }) {
            val icon = if (player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
            val action = stringResource(if (player.isPlaying) R.string.film_pause else R.string.film_play)
            Icon(painterResource(icon), action, tint = colors.onSurface)
        }
        Slider(
            slider,
            onValueChange = { slider.value = it },
            Modifier.weight(1f).semantics { contentDescription = name },
            onValueChangeFinished = { player.seek((slider.value * length).toInt()) },
        )
        Text(
            "${filmLength((slider.value * length).toLong())} / ${filmLength(length.toLong())}",
            Modifier.padding(start = 12.dp).clearAndSetSemantics {},
            color = colors.onSurface,
        )
    }
}

@Composable
private fun FilmTrouble() {
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(R.string.film_trouble),
        Modifier.padding(24.dp).background(colors.surface, MaterialTheme.shapes.large).padding(16.dp),
        color = colors.onSurface,
    )
}

/** Gives the player its place on screen, for as long as there is one. */
private class Screen(
    private val player: FilmPlayer,
) : TextureView.SurfaceTextureListener {
    private var surface: Surface? = null

    override fun onSurfaceTextureAvailable(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        surface = Surface(texture).also(player::show)
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        player.show(null)
        surface?.release()
        return true
    }

    override fun onSurfaceTextureSizeChanged(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) = Unit

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}

private const val TICK = 200L
