package co.milcent.florilege.engine

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/** Made-up pictures: a few textured blocks whose place depends on [seed]. */
internal fun picture(
    seed: Int,
    width: Int = 640,
    height: Int = 480,
    shift: Int = 0,
    gain: Double = 1.0,
): Raster {
    val random = Random(seed)
    val waves = List(5) { Triple(random.nextDouble(1.0, 4.0), random.nextDouble(1.0, 4.0), random.nextDouble(2 * PI)) }
    val noise = Random(seed + 1)
    return Raster(
        width,
        height,
        IntArray(width * height) { i ->
            val x = (i % width + shift).toDouble() / width
            val y = (i / width).toDouble() / height
            val wave = waves.sumOf { (fx, fy, phase) -> sin(2 * PI * (fx * x + fy * y) + phase) } / 5
            val v = ((110 + 90 * wave + noise.nextInt(-12, 12)) * gain).toInt().coerceIn(0, 255)
            v shl 16 or (v shl 8) or v
        },
    )
}

/** Box blur: a missed focus. */
internal fun Raster.blurred(radius: Int = 3): Raster =
    Raster(
        width,
        height,
        IntArray(rgb.size) { i ->
            var sum = 0
            var n = 0
            for (dy in -radius..radius) {
                for (dx in -radius..radius) {
                    val x = i % width + dx
                    val y = i / width + dy
                    if (x in 0 until width && y in 0 until height) {
                        sum += rgb[y * width + x] and 0xFF
                        n++
                    }
                }
            }
            val v = sum / n
            v shl 16 or (v shl 8) or v
        },
    )

internal fun photo(
    id: String,
    seconds: Double = 0.0,
    width: Int = 4000,
    height: Int = 3000,
) = Photo(
    id = id,
    fileName = "$id.jpg",
    takenAt = (seconds * 1000).toLong(),
    width = width,
    height = height,
    fileSize = 3_000_000,
    camera = "Pixel",
)

internal fun shot(
    photo: Photo,
    image: Raster,
    faces: List<FaceBox> = emptyList(),
    readings: List<FaceReading?> = emptyList(),
    text: String = "",
    composition: Composition = Composition.of(image),
) = Shot(photo, Fingerprint.of(image), Quality.of(image), faces, readings, text, composition, Paper.isPage(image))

internal fun face(
    size: Double = 0.3,
    person: String? = "anna",
    left: Double = 0.3,
) = FaceBox(left, 0.3, left + size, 0.3 + size, person)

internal fun reading(
    eyes: Double = 0.9,
    sharpness: Double = 10.0,
    smile: Double = 0.5,
) = FaceReading(eyes, smile, 0.9, sharpness)

/** A red ball in front of the sea; the horizon leans by [tilt] degrees, the right side going down. */
internal fun seaside(
    tilt: Double = 0.0,
    ball: Int = 320,
    width: Int = 640,
    height: Int = 480,
): Raster {
    val noise = Random(7)
    return Raster(
        width,
        height,
        IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val n = noise.nextInt(-6, 6)
            val sky = y < height * 0.4 + (x - width / 2) * tan(Math.toRadians(tilt))
            if (hypot(x - ball.toDouble(), y - 330.0) < 70) {
                rgb(215 + n, 45 + n, 40 + n)
            } else if (sky) {
                rgb(150 + n, 180 + n, 205 + n)
            } else {
                rgb(95 + n, 130 + n, 150 + n)
            }
        },
    )
}

private fun rgb(
    r: Int,
    g: Int,
    b: Int,
) = r shl 16 or (g shl 8) or b
