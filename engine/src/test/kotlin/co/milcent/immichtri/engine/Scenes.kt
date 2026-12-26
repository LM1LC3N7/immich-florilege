package co.milcent.immichtri.engine

import kotlin.math.PI
import kotlin.math.sin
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
) = Shot(photo, Fingerprint.of(image), Quality.of(image), faces, readings, text)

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
