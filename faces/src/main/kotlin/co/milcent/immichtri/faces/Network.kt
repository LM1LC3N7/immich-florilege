package co.milcent.immichtri.faces

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Runs a small neural network, in plain Kotlin: only the operations of the two models of [ModelFaceReader].
 *
 * It replaces ONNX Runtime in the app: 29 MB of native code, 80 % of the download, for two models of this
 * size. The tests check it against that library.
 *
 * All is prepared once: shapes are fixed, and arrays are shared by the steps that do not need them at the
 * same time. The inner loops are written so that Android's compiler turns them into vector instructions:
 * nothing but sums and products on consecutive values. Not thread safe.
 */
internal class Network(
    model: Model,
    vararg inputShape: Int,
) {
    private class Tensor(
        val shape: IntArray,
        val data: FloatArray,
    ) {
        /** Of one channel, when the shape is batch, channels, height, width. */
        val plane get() = shape[2] * shape[3]
    }

    private val weights = model.weights
    private val tensors = HashMap<String, Tensor>()

    /** Trained values: their arrays are never lent to a step. */
    private val constants = HashSet<String>()
    private val steps = ArrayList<() -> Unit>()

    /** Arrays that no later step reads, by size. */
    private val free = HashMap<Int, ArrayDeque<FloatArray>>()

    val input = FloatArray(size(inputShape))
    val outputs: List<FloatArray>

    init {
        weights.forEach { (name, weight) ->
            if (weight.integers.isEmpty()) tensors[name] = Tensor(weight.shape, weight.floats)
            constants += name
        }
        tensors[model.input] = Tensor(inputShape, input)
        val lastUse = HashMap<String, Int>()
        model.nodes.forEachIndexed { index, node -> node.inputs.forEach { lastUse[it] = index } }
        model.nodes.forEachIndexed { index, node ->
            tensors[node.outputs.single()] = prepare(node)
            node.inputs.distinct().forEach { name ->
                if (lastUse[name] == index && name !in constants && name != model.input && name !in model.outputs) {
                    val data = tensors.getValue(name).data
                    free.getOrPut(data.size) { ArrayDeque() } += data
                }
            }
        }
        outputs = model.outputs.map { tensors.getValue(it).data }
        tensors.clear()
        free.clear()
    }

    /** From [input] to [outputs]. */
    fun run() = steps.forEach { it() }

    private fun prepare(node: Model.Node): Tensor {
        val x = tensors.getValue(node.inputs[0])
        if (node.type == "Cast") {
            // Only from 16 to 32 bits, done while reading the file.
            check(node.inputs[0] in constants) { "Other cast" }
            constants += node.outputs
            return x
        }
        return when (node.type) {
            "Conv" -> conv(node, x)
            "PRelu" -> prelu(x, tensors.getValue(node.inputs[1]))
            "Add" -> combine(x, tensors.getValue(node.inputs[1])) { a, b -> a + b }
            "Sub" -> combine(x, tensors.getValue(node.inputs[1])) { a, b -> a - b }
            "Mul" -> combine(x, tensors.getValue(node.inputs[1])) { a, b -> a * b }
            "Div" -> combine(x, tensors.getValue(node.inputs[1])) { a, b -> a / b }
            "Neg" -> each(x) { -it }
            "Sqrt" -> each(x) { sqrt(it) }
            "Reciprocal" -> each(x) { 1 / it }
            "Relu" -> each(x) { max(it, 0f) }
            "Sigmoid" -> each(x) { 1 / (1 + exp(-it)) }
            "ReduceMean" -> reduce(x, node.ints.getValue("axes"), mean = true)
            "ReduceSum" -> reduce(x, integers(node, 1).asList(), mean = false)
            "Transpose" -> transpose(x, node.ints.getValue("perm"))
            "Reshape" -> reshape(x, integers(node, 1))
            "Squeeze" -> reshape(x, IntArray(x.shape.size) { x.shape[it] }.drop(1).toIntArray())
            "Slice" -> slice(x, integers(node, 1), integers(node, 2), integers(node, 3))
            "Concat" -> concat(node.inputs.map(tensors::getValue), node.ints.getValue("axis").single())
            "Pad" -> pad(x, integers(node, 1))
            "MaxPool" -> maxPool(node, x)
            else -> error("Operation ${node.type}")
        }
    }

    private fun integers(
        node: Model.Node,
        index: Int,
    ) = weights.getValue(node.inputs[index]).integers

    private fun size(shape: IntArray) = shape.fold(1, Int::times)

    private fun tensor(vararg shape: Int): Tensor {
        val size = size(shape)
        return Tensor(shape, free[size]?.removeLastOrNull() ?: FloatArray(size))
    }

    private inline fun step(
        out: Tensor,
        crossinline work: () -> Unit,
    ): Tensor {
        steps += { work() }
        return out
    }

    private inline fun each(
        x: Tensor,
        crossinline change: (Float) -> Float,
    ): Tensor {
        val out = tensor(*x.shape)
        return step(out) { for (i in x.data.indices) out.data[i] = change(x.data[i]) }
    }

    /** Where each value of [shape] is found in [x], whose sides of 1 are repeated. */
    private fun spread(
        x: Tensor,
        shape: IntArray,
    ): IntArray {
        val missing = shape.size - x.shape.size
        val strides = IntArray(shape.size)
        var stride = 1
        for (axis in x.shape.indices.reversed()) {
            if (x.shape[axis] != 1) strides[axis + missing] = stride
            stride *= x.shape[axis]
        }
        return positions(shape, strides)
    }

    /** Where each value of [shape] is found, one step along an axis being a jump of its stride. */
    private fun positions(
        shape: IntArray,
        strides: IntArray,
        start: Int = 0,
    ): IntArray {
        var positions = intArrayOf(start)
        for (axis in shape.indices) {
            val before = positions
            val side = shape[axis]
            positions = IntArray(before.size * side) { before[it / side] + it % side * strides[axis] }
        }
        return positions
    }

    /** The shape of a result where the sides of 1 are repeated. */
    private fun common(
        a: IntArray,
        b: IntArray,
    ): IntArray {
        val rank = max(a.size, b.size)
        return IntArray(rank) { axis ->
            val first = a.getOrElse(axis - rank + a.size) { 1 }
            val second = b.getOrElse(axis - rank + b.size) { 1 }
            check(first == second || first == 1 || second == 1) { "Sides $first and $second" }
            max(first, second)
        }
    }

    private inline fun combine(
        a: Tensor,
        b: Tensor,
        crossinline operation: (Float, Float) -> Float,
    ): Tensor {
        if (a.shape.contentEquals(b.shape)) {
            val out = tensor(*a.shape)
            return step(out) { for (i in out.data.indices) out.data[i] = operation(a.data[i], b.data[i]) }
        }
        val shape = common(a.shape, b.shape)
        val out = tensor(*shape)
        val inA = spread(a, shape)
        val inB = spread(b, shape)
        return step(out) { for (i in out.data.indices) out.data[i] = operation(a.data[inA[i]], b.data[inB[i]]) }
    }

    private fun prelu(
        x: Tensor,
        slope: Tensor,
    ): Tensor {
        check(slope.data.size == x.shape[1]) { "One slope for each channel" }
        val out = tensor(*x.shape)
        val plane = x.plane
        return step(out) {
            for (channel in slope.data.indices) {
                val factor = slope.data[channel]
                for (i in channel * plane until (channel + 1) * plane) {
                    val value = x.data[i]
                    // Without a branch, which the processor would often guess wrong.
                    out.data[i] = max(value, 0f) + factor * min(value, 0f)
                }
            }
        }
    }

    private fun reduce(
        x: Tensor,
        axes: List<Int>,
        mean: Boolean,
    ): Tensor {
        val rank = x.shape.size
        val reduced = axes.map { (it + rank) % rank }
        val out = tensor(*IntArray(rank) { if (it in reduced) 1 else x.shape[it] })
        val target = spread(out, x.shape)
        val scale = if (mean) out.data.size.toFloat() / x.data.size else 1f
        return step(out) {
            out.data.fill(0f)
            for (i in target.indices) out.data[target[i]] += x.data[i]
            for (i in out.data.indices) out.data[i] *= scale
        }
    }

    private fun strides(shape: IntArray): IntArray {
        val strides = IntArray(shape.size) { 1 }
        for (axis in shape.size - 2 downTo 0) strides[axis] = strides[axis + 1] * shape[axis + 1]
        return strides
    }

    private fun gather(
        x: Tensor,
        shape: IntArray,
        from: IntArray,
    ): Tensor {
        val out = tensor(*shape)
        return step(out) { for (i in from.indices) out.data[i] = x.data[from[i]] }
    }

    private fun transpose(
        x: Tensor,
        order: List<Int>,
    ): Tensor {
        val strides = strides(x.shape)
        val shape = IntArray(order.size) { x.shape[order[it]] }
        return gather(x, shape, positions(shape, IntArray(order.size) { strides[order[it]] }))
    }

    private fun slice(
        x: Tensor,
        starts: IntArray,
        ends: IntArray,
        axes: IntArray,
    ): Tensor {
        val shape = x.shape.copyOf()
        val strides = strides(x.shape)
        var start = 0
        for (i in axes.indices) {
            check(starts[i] >= 0 && ends[i] >= 0) { "Counted from the end" }
            start += starts[i] * strides[axes[i]]
            shape[axes[i]] = min(ends[i], x.shape[axes[i]]) - starts[i]
        }
        return gather(x, shape, positions(shape, strides, start))
    }

    /** A copy: arrays are shared between steps, and two names for one would be read after its reuse. */
    private fun reshape(
        x: Tensor,
        wanted: IntArray,
    ): Tensor {
        val known = wanted.filter { it != -1 }.fold(1, Int::times)
        val out = tensor(*IntArray(wanted.size) { if (wanted[it] == -1) x.data.size / known else wanted[it] })
        check(out.data.size == x.data.size) { "Sizes" }
        return step(out) { x.data.copyInto(out.data) }
    }

    private fun concat(
        parts: List<Tensor>,
        axis: Int,
    ): Tensor {
        val shape = parts[0].shape.copyOf()
        shape[axis] = parts.sumOf { it.shape[axis] }
        val out = tensor(*shape)
        val strides = strides(shape)
        var start = 0
        val targets =
            parts.map { part ->
                positions(part.shape, strides, start).also { start += part.shape[axis] * strides[axis] }
            }
        return step(out) {
            parts.forEachIndexed { index, part ->
                val target = targets[index]
                for (i in target.indices) out.data[target[i]] = part.data[i]
            }
        }
    }

    /** Only more channels, full of zeros, after the others. */
    private fun pad(
        x: Tensor,
        pads: IntArray,
    ): Tensor {
        check(pads.size == 8 && pads.indices.all { it == 5 || pads[it] == 0 }) { "Other sides" }
        val out = tensor(x.shape[0], x.shape[1] + pads[5], x.shape[2], x.shape[3])
        return step(out) {
            x.data.copyInto(out.data)
            out.data.fill(0f, x.data.size)
        }
    }

    private fun maxPool(
        node: Model.Node,
        x: Tensor,
    ): Tensor {
        val two = listOf(2, 2)
        check(node.ints["kernel_shape"] == two && node.ints["strides"] == two && "pads" !in node.ints) { "Other pool" }
        val (batch, channels, height, width) = x.shape
        val out = tensor(batch, channels, height / 2, width / 2)
        return step(out) {
            val values = x.data
            var target = 0
            for (channel in 0 until channels) {
                for (y in 0 until height / 2) {
                    var i = (channel * height + 2 * y) * width
                    repeat(width / 2) {
                        out.data[target++] =
                            max(max(values[i], values[i + 1]), max(values[i + width], values[i + width + 1]))
                        i += 2
                    }
                }
            }
        }
    }

    private fun conv(
        node: Model.Node,
        x: Tensor,
    ): Tensor {
        val weight = tensors.getValue(node.inputs[1])
        val bias = tensors.getValue(node.inputs[2]).data
        val (stride, strideX) = node.ints.getValue("strides")
        val (top, left, bottom, right) = node.ints["pads"] ?: listOf(0, 0, 0, 0)
        val groups = node.ints.getValue("group").single()
        val (channels, depth, kernelHeight, kernelWidth) = weight.shape
        check(stride == strideX && node.ints.getValue("dilations").all { it == 1 }) { "Other convolution" }
        check(depth * groups == x.shape[1]) { "Channels" }
        val out =
            tensor(
                x.shape[0],
                channels,
                (x.shape[2] + top + bottom - kernelHeight) / stride + 1,
                (x.shape[3] + left + right - kernelWidth) / stride + 1,
            )
        if (groups == 1) {
            // The points under the kernel become channels: what remains is a mix of channels.
            val spread = if (kernelHeight * kernelWidth * stride == 1) x else unfold(x, weight, stride, top, left, out)
            return step(out) { mix(spread, weight.data, bias, out) }
        }
        check(stride == 1 && depth == 1 && channels == groups) { "Other groups" }
        return step(out) {
            for (channel in 0 until channels) {
                out.data.fill(bias[channel], channel * out.plane, (channel + 1) * out.plane)
                for (dy in 0 until kernelHeight) {
                    for (dx in 0 until kernelWidth) {
                        val factor = weight.data[(channel * kernelHeight + dy) * kernelWidth + dx]
                        slide(x, out, channel, factor, dy - top, dx - left)
                    }
                }
            }
        }
    }

    /** One channel for each channel of [x] and each place of the kernel; zeros outside the picture. */
    private fun unfold(
        x: Tensor,
        weight: Tensor,
        stride: Int,
        top: Int,
        left: Int,
        out: Tensor,
    ): Tensor {
        val (_, _, kernelHeight, kernelWidth) = weight.shape
        val (_, sources, height, width) = x.shape
        val (_, _, outHeight, outWidth) = out.shape
        val spread = tensor(1, sources * kernelHeight * kernelWidth, outHeight, outWidth)
        steps += {
            spread.data.fill(0f)
            var target = 0
            for (source in 0 until sources) {
                for (place in 0 until kernelHeight * kernelWidth) {
                    val dy = place / kernelWidth - top
                    val dx = place % kernelWidth - left
                    for (y in 0 until outHeight) {
                        val row = y * stride + dy
                        if (row in 0 until height) {
                            val origin = (source * height + row) * width + dx
                            for (i in max(0, -dx) until min(outWidth, (width - 1 - dx) / stride + 1)) {
                                spread.data[target + i] = x.data[origin + i * stride]
                            }
                        }
                        target += outWidth
                    }
                }
            }
        }
        // Read by the next step only.
        free.getOrPut(spread.data.size) { ArrayDeque() } += spread.data
        return spread
    }

    /** Adds one value of the kernel, at [dy] and [dx], to a whole channel. */
    private fun slide(
        x: Tensor,
        out: Tensor,
        channel: Int,
        factor: Float,
        dy: Int,
        dx: Int,
    ) {
        val (_, _, height, width) = x.shape
        val (_, _, outHeight, outWidth) = out.shape
        // Outside the picture there is nothing to add.
        val from = max(0, -dx)
        val to = min(outWidth, width - dx)
        for (y in max(0, -dy) until min(outHeight, height - dy)) {
            val origin = (channel * height + y + dy) * width + dx
            add(out.data, (channel * outHeight + y) * outWidth + from, x.data, origin + from, factor, to - from)
        }
    }

    /** Each point of [out] is a mix of the channels of the same point: nearly all the time is spent here. */
    private fun mix(
        x: Tensor,
        weight: FloatArray,
        bias: FloatArray,
        out: Tensor,
    ) {
        val plane = x.plane
        val sources = x.shape[1]
        // By pieces that stay in the fastest memory of the processor.
        for (start in 0 until plane step PIECE) {
            val count = min(PIECE, plane - start)
            for (channel in bias.indices) {
                val target = channel * plane + start
                out.data.fill(bias[channel], target, target + count)
                val row = channel * sources
                var source = 0
                while (source + 4 <= sources) {
                    add4(out.data, target, x.data, source * plane + start, plane, weight, row + source, count)
                    source += 4
                }
                while (source < sources) {
                    add(out.data, target, x.data, source * plane + start, weight[row + source], count)
                    source++
                }
            }
        }
    }

    private fun add(
        out: FloatArray,
        target: Int,
        values: FloatArray,
        origin: Int,
        factor: Float,
        count: Int,
    ) {
        for (i in 0 until count) out[target + i] += factor * values[origin + i]
    }

    /** Four channels at once: the result is read and written once instead of four times. */
    private fun add4(
        out: FloatArray,
        target: Int,
        values: FloatArray,
        origin: Int,
        plane: Int,
        weight: FloatArray,
        row: Int,
        count: Int,
    ) {
        val a = weight[row]
        val b = weight[row + 1]
        val c = weight[row + 2]
        val d = weight[row + 3]
        val second = origin + plane
        val third = second + plane
        val fourth = third + plane
        for (i in 0 until count) {
            out[target + i] = out[target + i] + a * values[origin + i] + b * values[second + i] +
                c * values[third + i] + d * values[fourth + i]
        }
    }

    private companion object {
        const val PIECE = 512
    }
}
