package co.milcent.florilege.faces

import co.milcent.florilege.immich.readFrom
import co.milcent.florilege.immich.writeTo
import kotlinx.coroutines.await
import kotlin.js.Promise

/** The module in `web/faces`, with the two models that it will run. */
internal class Networks private constructor(
    private val rust: Rust,
    private val files: Map<String, JsAny>,
) {
    fun load(
        name: String,
        vararg shape: Int,
    ): Network {
        val file = files.getValue(name)
        val size = byteCount(file)
        val room = rust.room((size + 3) / 4)
        put(rust.memory, room, file)
        val sides = rust.room(shape.size)
        shape.forEachIndexed { i, side -> putWord(rust.memory, sides + i * 4, side) }
        val network = rust.load(room, size, sides, shape.size)
        check(network != 0) { name }
        return Network(rust, network, shape.fold(1, Int::times))
    }

    companion object {
        private val NAMES = listOf("face_landmarks_detector.onnx", "face_blendshapes.onnx")

        suspend fun load(): Networks = Networks(module("faces.wasm").await(), NAMES.associateWith { file(it).await() })
    }
}

/** Looks like the one that the phone runs, for [ModelFaceReader]. */
internal class Network(
    private val rust: Rust,
    private val network: Int,
    inputSize: Int,
) {
    val input = FloatArray(inputSize)
    val outputs: List<FloatArray> =
        generateSequence(0) { it + 1 }
            .map { rust.output_size(network, it) }
            .takeWhile { it > 0 }
            .map { FloatArray(it) }
            .toList()

    fun run() {
        input.writeTo(rust.memory, rust.input(network))
        rust.run(network)
        outputs.forEachIndexed { index, values -> values.readFrom(rust.memory, rust.output(network, index)) }
    }
}

@Suppress("ktlint:standard:function-naming", "FunctionName")
internal external interface Rust : JsAny {
    val memory: JsAny

    fun room(words: Int): Int

    fun load(
        file: Int,
        size: Int,
        shape: Int,
        rank: Int,
    ): Int

    fun input(network: Int): Int

    fun output(
        network: Int,
        index: Int,
    ): Int

    fun output_size(
        network: Int,
        index: Int,
    ): Int

    fun run(network: Int)
}

private fun module(url: String): Promise<Rust> =
    js(
        "fetch(url).then((it) => it.arrayBuffer()).then((it) => WebAssembly.instantiate(it)).then((it) => it.instance.exports)",
    )

private fun file(url: String): Promise<JsAny> =
    js("fetch(url).then((it) => { if (!it.ok) throw new Error(url); return it.arrayBuffer(); })")

private fun byteCount(file: JsAny): Int = js("file.byteLength")

private fun put(
    memory: JsAny,
    address: Int,
    file: JsAny,
): Unit = js("{ new Uint8Array(memory.buffer).set(new Uint8Array(file), address); }")

private fun putWord(
    memory: JsAny,
    address: Int,
    value: Int,
): Unit = js("{ new DataView(memory.buffer).setUint32(address, value, true); }")
