package co.milcent.florilege

import co.milcent.florilege.engine.FaceReader
import co.milcent.florilege.engine.Raster
import co.milcent.florilege.faces.ModelFaceReader
import co.milcent.florilege.faces.Networks
import co.milcent.florilege.immich.Credential
import co.milcent.florilege.immich.Door
import co.milcent.florilege.immich.ImmichApi
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.ImmichSource
import co.milcent.florilege.immich.Pace
import co.milcent.florilege.immich.PictureReader
import co.milcent.florilege.immich.Simulation
import co.milcent.florilege.immich.decode
import co.milcent.florilege.immich.toPixels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

/** Runs beside the page: the same search as on the phone ([Simulation]), told to the page scene by scene. */
fun main() {
    val worker = Worker(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    listen { worker.on(WIRE.decodeFromString(Request.serializer(), it)) }
}

private class Worker(
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var answered = HashSet<String>()
    private val isHungry = MutableStateFlow(true)
    private val networks = CompletableDeferred<ModelFaceReader>()

    init {
        // Ready for the first scene, without making the list wait.
        scope.launch {
            try {
                networks.complete(ModelFaceReader(Networks.load()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Of any kind: what the browser refuses is not always told as one of its own errors.
                networks.completeExceptionally(IllegalStateException("No face module", e))
            }
        }
    }

    fun on(request: Request) {
        when (request) {
            is Request.Rest -> {
                isHungry.value = request.isHungry
            }

            is Request.Answered -> {
                answered += request.ids
            }

            is Request.Search -> {
                val before = job
                job =
                    scope.launch {
                        before?.cancelAndJoin()
                        answered = request.answered.toHashSet()
                        isHungry.value = true
                        search(request)
                    }
            }
        }
    }

    private suspend fun search(request: Request.Search) {
        val clock = Clock()
        val api = ImmichApi(request.origin, Credential.ApiKey(request.key))
        val pace =
            object : Pace {
                override suspend fun awake() {
                    // Lets the messages of the page in, between two photos.
                    delay(0)
                }

                override suspend fun hungry() {
                    isHungry.first { it }
                }
            }
        try {
            val faces = networks.await()
            val simulation =
                Simulation(
                    ImmichSource(api, request.userId),
                    clock.timed(api),
                    clock.timed(faces),
                    pace,
                    request.selection,
                )
            var looked = 0
            simulation.run(request.order, answered = { it in answered }).collect { result ->
                looked += result.photoIds.size
                val scenes = result.scenes.map(::WaitingScene)
                tell(News.Found(request.number, scenes, looked, clock.times(scenes.isNotEmpty())))
                result.mistake?.let { warn("A group was left out: ${it::class.simpleName}") }
            }
            tell(News.Finished(request.number, clock.times()))
        } catch (e: IOException) {
            val status = (e as? ImmichException)?.status
            tell(News.Lost(request.number, status == 401, status?.toString() ?: "network"))
        } catch (e: IllegalStateException) {
            tell(News.Lost(request.number, isRefused = false, "faces: ${e.message}"))
        }
    }

    init {
        Door.onClosed = { tell(News.Closed) }
        if (isSlow()) tell(News.Slow)
    }

    private fun tell(news: News) = post(WIRE.encodeToString(News.serializer(), news))
}

/** Adds up what each part of the work takes. */
private class Clock {
    private val start = now()
    private var times = Times()
    private val counted = HashSet<String>()

    fun times(isScene: Boolean = false): Times {
        val total = now() - start
        times = times.copy(total = total, first = times.first ?: total.takeIf { isScene })
        return times
    }

    fun timed(api: ImmichApi): PictureReader = Pictures(api)

    fun timed(faces: FaceReader) =
        FaceReader { image, box ->
            val before = now()
            faces.read(image, box).also {
                val time = now() - before
                times = times.copy(faces = times.faces + 1, faceTime = times.faceTime + time)
            }
        }

    /** Reads a picture with the decoder of the browser. A few files stay at hand: the faces are read later. */
    private inner class Pictures(
        private val api: ImmichApi,
    ) : PictureReader {
        private val files = LinkedHashMap<String, ByteArray>()

        override suspend fun prepare(photoId: String) {
            if (photoId in files) return
            val before = now()
            val file = api.preview(photoId)
            if (counted.add(photoId)) {
                times =
                    times.copy(photos = times.photos + 1, download = times.download + now() - before)
            }
            files[photoId] = file
            if (files.size > FILES) files.remove(files.keys.first())
        }

        override suspend fun read(photoId: String): Raster? {
            prepare(photoId)
            val before = now()
            // A format that this browser does not know: the photo takes no part.
            val picture = decode(files.getValue(photoId)) ?: return null
            val image = Raster(picture.width, picture.height, picture.bytes.toPixels())
            times = times.copy(decode = times.decode + now() - before)
            return image
        }

        override fun <T> timed(work: () -> T): T {
            val before = now()
            val faces = times.faceTime
            return work().also {
                times = times.copy(measure = times.measure + now() - before - (times.faceTime - faces))
            }
        }
    }

    private companion object {
        /** Of half a megabyte each. */
        const val FILES = 40
    }
}

/**
 * Some browsers, Vanadium on GrapheneOS first, do not compile the page unless the person allows it. Nothing tells it but
 * the time of a small calculation: under 3 ms on a computer, 24 and more when it is not compiled. One quick
 * answer is enough to know: a computer that does ten things at once is slow too, but not each time.
 */
private fun isSlow() = (1..TRIES).none { timeOfLoop() <= SLOW }

private fun timeOfLoop(): Double {
    // Tables, as in the engine: these are what a browser that does not compile is the slowest at.
    val values = FloatArray(1_000) { it.toFloat() }
    val before = now()
    repeat(100) {
        for (i in 1 until values.lastIndex) values[i] = (values[i - 1] + 2 * values[i] + values[i + 1]) / 4
    }
    val time = now() - before
    // Used, or the compiler could leave the loop out.
    return if (values[500].isNaN()) 0.0 else time
}

/** In milliseconds. */
private const val SLOW = 20.0
private const val TRIES = 20

private fun now(): Double = js("performance.now()")

private fun post(text: String): Unit = js("{ self.postMessage(text); }")

/** Never an address, a name or a file name. */
private fun warn(text: String): Unit = js("{ console.warn(text); }")

private fun listen(onText: (String) -> Unit): Unit =
    js(
        "{ const early = self.early || []; self.early = null; self.onmessage = (it) => onText(it.data); early.forEach(onText); }",
    )
