package co.milcent.immichtri.faces

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The part of an ONNX file that [Network] needs: the operations in their order, and the trained values. */
internal class Model(
    val nodes: List<Node>,
    val weights: Map<String, Weight>,
    val input: String,
    val outputs: List<String>,
) {
    class Node(
        val type: String,
        val inputs: List<String>,
        val outputs: List<String>,
        val ints: Map<String, List<Int>>,
    )

    /** Either [floats], or [integers] for what describes a shape. */
    class Weight(
        val shape: IntArray,
        val floats: FloatArray,
        val integers: IntArray,
    )

    companion object {
        private const val LARGEST = Int.MAX_VALUE.toLong()
        private const val FLOAT = 1
        private const val INT64 = 7
        private const val FLOAT16 = 10

        /** Field numbers from onnx.proto, which never change. */
        fun parse(file: ByteArray): Model {
            val nodes = ArrayList<Node>()
            val weights = HashMap<String, Weight>()
            val inputs = ArrayList<String>()
            val outputs = ArrayList<String>()
            Message(file).message(7) { field, graph ->
                when (field) {
                    1 -> nodes += node(graph.message())
                    5 -> weight(graph.message()).let { (name, weight) -> weights[name] = weight }
                    11 -> graph.message().message(1) { name -> inputs += name }
                    12 -> graph.message().message(1) { name -> outputs += name }
                    else -> graph.skip()
                }
            }
            return Model(nodes, weights, inputs.single { it !in weights }, outputs)
        }

        private fun node(message: Message): Node {
            var type = ""
            val inputs = ArrayList<String>()
            val outputs = ArrayList<String>()
            val ints = HashMap<String, List<Int>>()
            message.read { field ->
                when (field) {
                    1 -> inputs += message.text()
                    2 -> outputs += message.text()
                    4 -> type = message.text()
                    5 -> attribute(message.message()).let { (name, values) -> ints[name] = values }
                    else -> message.skip()
                }
            }
            return Node(type, inputs, outputs, ints)
        }

        private fun attribute(message: Message): Pair<String, List<Int>> {
            var name = ""
            val values = ArrayList<Int>()
            message.read { field ->
                when (field) {
                    1 -> name = message.text()
                    3, 8 -> message.integers { values += it.toInt() }
                    else -> message.skip()
                }
            }
            return name to values
        }

        private fun weight(message: Message): Pair<String, Weight> {
            val shape = ArrayList<Int>()
            var type = 0
            var name = ""
            var raw = ByteBuffer.allocate(0)
            message.read { field ->
                when (field) {
                    1 -> message.integers { shape += it.toInt() }
                    2 -> message.integers { type = it.toInt() }
                    8 -> name = message.text()
                    9 -> raw = message.bytes()
                    else -> message.skip()
                }
            }
            val size = shape.fold(1, Int::times)
            var floats = FloatArray(0)
            var integers = IntArray(0)
            when (type) {
                FLOAT -> floats = FloatArray(size) { raw.getFloat() }

                FLOAT16 -> floats = FloatArray(size) { half(raw.getShort().toInt() and 0xFFFF) }

                // "To the end" is written as the largest number: the conversion keeps it large.
                INT64 -> integers = IntArray(size) { raw.getLong().coerceIn(-LARGEST, LARGEST).toInt() }

                else -> error("Type $type of $name")
            }
            check(!raw.hasRemaining()) { "Size of $name" }
            return name to Weight(shape.toIntArray(), floats, integers)
        }

        /** A number written on 16 bits. */
        private fun half(bits: Int): Float {
            val sign = if (bits and 0x8000 != 0) -1f else 1f
            val exponent = bits shr 10 and 0x1F
            val fraction = bits and 0x3FF
            check(exponent != 0x1F) { "Not a finite weight" }
            // Dividing by a power of two is exact.
            if (exponent == 0) return sign * fraction / (1 shl 24)
            return Float.fromBits((bits and 0x8000 shl 16) or (exponent + 112 shl 23) or (fraction shl 13))
        }
    }

    /** Protocol Buffers, as little as it takes: numbered fields, each a number or a run of bytes. */
    private class Message(
        private val bytes: ByteBuffer,
    ) {
        private var wire = 0

        constructor(bytes: ByteArray) : this(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN))

        fun read(onField: (Int) -> Unit) {
            while (bytes.hasRemaining()) {
                val key = number().toInt()
                wire = key and 7
                onField(key ushr 3)
            }
        }

        /** Reads the fields of the message found in [wanted]. */
        fun message(
            wanted: Int,
            onField: (Int, Message) -> Unit,
        ) = read { field ->
            if (field == wanted) message().let { inside -> inside.read { onField(it, inside) } } else skip()
        }

        /** Reads the text found in [wanted]. */
        fun message(
            wanted: Int,
            onText: (String) -> Unit,
        ) = read { field -> if (field == wanted) onText(text()) else skip() }

        fun message() = Message(bytes())

        fun text(): String = Charsets.UTF_8.decode(bytes()).toString()

        fun bytes(): ByteBuffer {
            check(wire == 2) { "Not a run of bytes" }
            val size = number().toInt()
            val part = bytes.slice().order(ByteOrder.LITTLE_ENDIAN)
            part.limit(size)
            bytes.position(bytes.position() + size)
            return part
        }

        /** One number, or several in a row. */
        fun integers(onNumber: (Long) -> Unit) {
            if (wire == 0) return onNumber(number())
            val inside = message()
            while (inside.bytes.hasRemaining()) onNumber(inside.number())
        }

        fun skip() {
            when (wire) {
                0 -> number()
                1 -> bytes.position(bytes.position() + 8)
                2 -> bytes()
                5 -> bytes.position(bytes.position() + 4)
                else -> error("Wire type $wire")
            }
        }

        private fun number(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                val byte = bytes.get().toInt()
                value = value or ((byte and 0x7F).toLong() shl shift)
                if (byte >= 0) return value
                shift += 7
                check(shift < 64) { "Number too long" }
            }
        }
    }
}
