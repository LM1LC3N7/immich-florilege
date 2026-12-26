package co.milcent.immichtri.faces

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import co.milcent.immichtri.engine.FaceBox
import co.milcent.immichtri.engine.FaceReader
import co.milcent.immichtri.engine.FaceReading
import co.milcent.immichtri.engine.Gray
import co.milcent.immichtri.engine.Quality
import co.milcent.immichtri.engine.Raster
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Reads the eyes and the smile of a face with two small models that run on the device.
 *
 * Immich already says where the faces are, so there is no detection here: the first model places 478
 * points on the face, the second one turns them into expressions. Not thread safe.
 */
class OnnxFaceReader :
    FaceReader,
    AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val landmarks = session("face_landmarks_detector.onnx")
    private val expressions = session("face_blendshapes.onnx")

    private fun session(name: String): OrtSession {
        val bytes = checkNotNull(OnnxFaceReader::class.java.getResourceAsStream(name)) { name }.use { it.readBytes() }
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            environment.createSession(bytes, options)
        }
    }

    /** Square cut out of the picture, turned so that the eyes are level. */
    private class Crop(
        val centerX: Double,
        val centerY: Double,
        val side: Double,
        val angle: Double,
    ) {
        fun toImage(
            x: Double,
            y: Double,
        ): Pair<Double, Double> {
            val dx = (x / INPUT - 0.5) * side
            val dy = (y / INPUT - 0.5) * side
            return centerX + dx * cos(angle) - dy * sin(angle) to centerY + dx * sin(angle) + dy * cos(angle)
        }
    }

    override fun read(
        image: Raster,
        box: FaceBox,
    ): FaceReading? {
        val width = box.width * image.width
        val height = box.height * image.height
        if (max(width, height) < MIN_FACE) return null
        val first =
            Crop(
                (box.left + box.right) / 2 * image.width,
                (box.top + box.bottom) / 2 * image.height,
                max(width, height) * MARGIN,
                0.0,
            )
        // Second pass on the crop deduced from the points: level eyes, centered face.
        val rough = points(image, first) ?: return null
        val points = points(image, align(rough)) ?: return null
        val values = express(points)
        return FaceReading(
            eyesOpen = 1.0 - (values[BLINK_LEFT] + values[BLINK_RIGHT]) / 2,
            smile = (values[SMILE_LEFT] + values[SMILE_RIGHT]) / 2.0,
            frontal = frontal(points),
            sharpness = sharpness(image, points),
        )
    }

    private fun align(points: Array<Pair<Double, Double>>): Crop {
        val (rx, ry) = points[RIGHT_EYE]
        val (lx, ly) = points[LEFT_EYE]
        val left = points.minOf { it.first }
        val right = points.maxOf { it.first }
        val top = points.minOf { it.second }
        val bottom = points.maxOf { it.second }
        return Crop(
            (left + right) / 2,
            (top + bottom) / 2,
            max(right - left, bottom - top) * MARGIN,
            atan2(ly - ry, lx - rx),
        )
    }

    /** The points in pixels of the picture, null when the model sees no face there. */
    private fun points(
        image: Raster,
        crop: Crop,
    ): Array<Pair<Double, Double>>? {
        val input = FloatBuffer.allocate(INPUT * INPUT * 3)
        for (y in 0 until INPUT) {
            for (x in 0 until INPUT) {
                val (ix, iy) = crop.toImage(x + 0.5, y + 0.5)
                sample(image, ix - 0.5, iy - 0.5, input)
            }
        }
        input.rewind()
        val shape = longArrayOf(1, INPUT.toLong(), INPUT.toLong(), 3)
        OnnxTensor.createTensor(environment, input, shape).use { tensor ->
            landmarks.run(mapOf(landmarks.inputNames.first() to tensor)).use { result ->
                val presence = (result[1] as OnnxTensor).floatBuffer.get(0)
                if (presence < MIN_PRESENCE) return null
                val raw = (result[0] as OnnxTensor).floatBuffer
                return Array(POINTS) { i -> crop.toImage(raw[i * 3].toDouble(), raw[i * 3 + 1].toDouble()) }
            }
        }
    }

    private fun express(points: Array<Pair<Double, Double>>): FloatArray {
        val input = FloatBuffer.allocate(SUBSET.size * 2)
        for (i in SUBSET) {
            input.put(points[i].first.toFloat())
            input.put(points[i].second.toFloat())
        }
        input.rewind()
        OnnxTensor.createTensor(environment, input, longArrayOf(1, SUBSET.size.toLong(), 2)).use { tensor ->
            expressions.run(mapOf(expressions.inputNames.first() to tensor)).use { result ->
                val out = (result[0] as OnnxTensor).floatBuffer
                return FloatArray(out.remaining()).also(out::get)
            }
        }
    }

    /** 1 when the nose is midway between the cheeks, 0 in profile. */
    private fun frontal(points: Array<Pair<Double, Double>>): Double {
        fun distance(
            a: Int,
            b: Int,
        ) = hypot(points[a].first - points[b].first, points[a].second - points[b].second)
        val right = distance(NOSE, RIGHT_CHEEK)
        val left = distance(NOSE, LEFT_CHEEK)
        return 1 - abs(right - left) / (right + left).coerceAtLeast(1e-6)
    }

    /** Detail between the eyebrows and the mouth: no hair, no background. */
    private fun sharpness(
        image: Raster,
        points: Array<Pair<Double, Double>>,
    ): Double {
        val left = points.minOf { it.first }.roundToInt().coerceIn(0, image.width - 2)
        val right = points.maxOf { it.first }.roundToInt().coerceIn(left + 1, image.width)
        val top = points.minOf { it.second }.roundToInt().coerceIn(0, image.height - 2)
        val bottom = points.maxOf { it.second }.roundToInt().coerceIn(top + 1, image.height)
        val gray: Gray = image.gray(FACE_SIDE, left, top, right, bottom)
        return Quality.sharpness(gray, 4)
    }

    /** Bilinear, black outside the picture. */
    private fun sample(
        image: Raster,
        x: Double,
        y: Double,
        out: FloatBuffer,
    ) {
        val x0 = kotlin.math.floor(x).toInt()
        val y0 = kotlin.math.floor(y).toInt()
        val fx = (x - x0).toFloat()
        val fy = (y - y0).toFloat()
        var r = 0f
        var g = 0f
        var b = 0f
        for (dy in 0..1) {
            for (dx in 0..1) {
                val px = x0 + dx
                val py = y0 + dy
                if (px < 0 || py < 0 || px >= image.width || py >= image.height) continue
                val weight = (if (dx == 0) 1 - fx else fx) * (if (dy == 0) 1 - fy else fy)
                val p = image.rgb[py * image.width + px]
                r += weight * (p shr 16 and 0xFF)
                g += weight * (p shr 8 and 0xFF)
                b += weight * (p and 0xFF)
            }
        }
        out.put(r / 255f)
        out.put(g / 255f)
        out.put(b / 255f)
    }

    override fun close() {
        landmarks.close()
        expressions.close()
    }

    private companion object {
        const val INPUT = 256
        const val POINTS = 478
        const val MARGIN = 1.5
        const val MIN_PRESENCE = 0.5f

        /** Pixels; below this the eyes are a few pixels wide and their state is a guess. */
        const val MIN_FACE = 40
        const val FACE_SIDE = 160

        const val NOSE = 1
        const val RIGHT_EYE = 33
        const val LEFT_EYE = 263
        const val RIGHT_CHEEK = 234
        const val LEFT_CHEEK = 454

        const val BLINK_LEFT = 9
        const val BLINK_RIGHT = 10
        const val SMILE_LEFT = 44
        const val SMILE_RIGHT = 45

        /** Points expected by the expression model (MediaPipe's face_blendshapes_graph.cc). */
        val SUBSET =
            intArrayOf(
                0,
                1,
                4,
                5,
                6,
                7,
                8,
                10,
                13,
                14,
                17,
                21,
                33,
                37,
                39,
                40,
                46,
                52,
                53,
                54,
                55,
                58,
                61,
                63,
                65,
                66,
                67,
                70,
                78,
                80,
                81,
                82,
                84,
                87,
                88,
                91,
                93,
                95,
                103,
                105,
                107,
                109,
                127,
                132,
                133,
                136,
                144,
                145,
                146,
                148,
                149,
                150,
                152,
                153,
                154,
                155,
                157,
                158,
                159,
                160,
                161,
                162,
                163,
                168,
                172,
                173,
                176,
                178,
                181,
                185,
                191,
                195,
                197,
                234,
                246,
                249,
                251,
                263,
                267,
                269,
                270,
                276,
                282,
                283,
                284,
                285,
                288,
                291,
                293,
                295,
                296,
                297,
                300,
                308,
                310,
                311,
                312,
                314,
                317,
                318,
                321,
                323,
                324,
                332,
                334,
                336,
                338,
                356,
                361,
                362,
                365,
                373,
                374,
                375,
                377,
                378,
                379,
                380,
                381,
                382,
                384,
                385,
                386,
                387,
                388,
                389,
                390,
                397,
                398,
                400,
                402,
                405,
                409,
                415,
                454,
                466,
                468,
                469,
                470,
                471,
                472,
                473,
                474,
                475,
                476,
                477,
            )
    }
}
