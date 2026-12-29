@file:OptIn(UnsafeWasmMemoryApi::class)

package co.milcent.florilege.immich

import kotlin.wasm.unsafe.Pointer
import kotlin.wasm.unsafe.UnsafeWasmMemoryApi
import kotlin.wasm.unsafe.withScopedMemoryAllocator

// Kotlin keeps its arrays where JavaScript cannot look. Value by value, a picture would take longer to hand over than to
// compare: everything goes through a piece of plain memory that both see. The file where Kotlin puts these few lines of
// JavaScript calls it `importObject.intrinsics.memory`; another version of Kotlin may not, and then nothing works at all.

private const val WORD = 4

/** The bytes of a typed array, or of anything made of bytes. */
fun JsAny.toBytes(): ByteArray {
    val size = sizeOf(this)
    return withScopedMemoryAllocator { memory ->
        val room = memory.allocate(size + WORD)
        store(this, room.address.toInt())
        ByteArray(size) { (room + it).loadByte() }
    }
}

/** A copy that JavaScript owns. */
fun ByteArray.toJs(): JsAny =
    withScopedMemoryAllocator { memory ->
        val room = memory.allocate(size + WORD)
        forEachIndexed { i, byte -> (room + i).storeByte(byte) }
        copyOut(room.address.toInt(), size)
    }

/** The points of a canvas (red, green, blue, alpha), as [co.milcent.florilege.engine.Raster] wants them. */
fun JsAny.toPixels(): IntArray {
    val size = sizeOf(this)
    return withScopedMemoryAllocator { memory ->
        val room = memory.allocate(size + WORD)
        store(this, room.address.toInt())
        IntArray(size / WORD) {
            val p = (room + it * WORD).loadInt()
            (p and 0xFF shl 16) or (p and 0xFF00) or (p shr 16 and 0xFF)
        }
    }
}

/** Reads as many values as [this] holds, from the memory of another module. */
fun FloatArray.readFrom(
    memory: JsAny,
    address: Int,
) = withScopedMemoryAllocator { own ->
    val room = own.allocate(size * WORD)
    copyFrom(memory, address, room.address.toInt(), size * WORD)
    for (i in indices) this[i] = Float.fromBits((room + i * WORD).loadInt())
}

/** Writes them there. */
fun FloatArray.writeTo(
    memory: JsAny,
    address: Int,
) = withScopedMemoryAllocator { own ->
    val room = own.allocate(size * WORD)
    for (i in indices) (room + i * WORD).storeInt(this[i].toRawBits())
    copyTo(memory, address, room.address.toInt(), size * WORD)
}

private operator fun Pointer.plus(bytes: Int) = Pointer(address + bytes.toUInt())

private fun sizeOf(bytes: JsAny): Int = js("bytes.byteLength")

private fun store(
    bytes: JsAny,
    address: Int,
): Unit =
    js(
        """{
            const from = bytes.buffer ? new Uint8Array(bytes.buffer, bytes.byteOffset, bytes.byteLength) : new Uint8Array(bytes);
            new Uint8Array(importObject.intrinsics.memory.buffer).set(from, address);
        }""",
    )

private fun copyOut(
    address: Int,
    size: Int,
): JsAny = js("new Uint8Array(importObject.intrinsics.memory.buffer).slice(address, address + size)")

private fun copyFrom(
    memory: JsAny,
    from: Int,
    to: Int,
    size: Int,
): Unit =
    js("{ new Uint8Array(importObject.intrinsics.memory.buffer).set(new Uint8Array(memory.buffer, from, size), to); }")

private fun copyTo(
    memory: JsAny,
    to: Int,
    from: Int,
    size: Int,
): Unit =
    js("{ new Uint8Array(memory.buffer).set(new Uint8Array(importObject.intrinsics.memory.buffer, from, size), to); }")
