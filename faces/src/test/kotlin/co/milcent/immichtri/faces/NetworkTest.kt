package co.milcent.immichtri.faces

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.FloatBuffer
import kotlin.random.Random
import kotlin.system.measureNanoTime

/** ONNX Runtime says what the right figures are: it is only here for that, not in the app. */
class NetworkTest {
    @Test
    fun `the points are those of ONNX Runtime`() =
        compare("face_landmarks_detector.onnx", intArrayOf(1, 256, 256, 3), tolerance = 2e-3f) { it.nextFloat() }

    @Test
    fun `the expressions are those of ONNX Runtime`() =
        compare("face_blendshapes.onnx", intArrayOf(1, 146, 2), tolerance = 1e-4f) { 200 + 300 * it.nextFloat() }

    @Test
    fun `a damaged file is refused`() {
        val file = file("face_blendshapes.onnx")
        assertThrows(RuntimeException::class.java) { Model.parse(file.copyOf(file.size / 2)) }
    }

    private fun file(name: String) = checkNotNull(javaClass.getResourceAsStream(name)).use { it.readBytes() }

    private fun compare(
        name: String,
        shape: IntArray,
        tolerance: Float,
        value: (Random) -> Float,
    ) {
        val network = Network(Model.parse(file(name)), *shape)
        val environment = OrtEnvironment.getEnvironment()
        environment.createSession(file(name)).use { session ->
            // Several times: what a run leaves in the shared arrays must not change the next one.
            repeat(3) { seed ->
                val random = Random(seed)
                for (i in network.input.indices) network.input[i] = value(random)
                network.run()
                val sides = LongArray(shape.size) { shape[it].toLong() }
                OnnxTensor.createTensor(environment, FloatBuffer.wrap(network.input), sides).use { tensor ->
                    session.run(mapOf(session.inputNames.single() to tensor)).use { result ->
                        network.outputs.forEachIndexed { index, output ->
                            val expected = (result[index] as OnnxTensor).floatBuffer
                            assertEquals(expected.remaining(), output.size)
                            output.forEach { assertEquals(expected.get(), it, tolerance) }
                        }
                    }
                }
            }
        }
        repeat(30) { network.run() }
        println("$name: ${measureNanoTime { repeat(20) { network.run() } } / 20_000_000.0} ms")
    }
}
