package co.milcent.florilege.faces

import co.milcent.florilege.engine.FaceBox
import co.milcent.florilege.engine.Raster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

class ModelFaceReaderTest {
    @Test
    fun `the bundled models load and see no face in a plain picture`() {
        val gray = Raster(300, 300, IntArray(90_000) { 0x808080 })
        assertNull(ModelFaceReader().read(gray, FaceBox(0.2, 0.2, 0.8, 0.8)))
    }

    /**
     * Against the values published with MediaPipe for its own test picture (portrait.jpg).
     * It is not in this repository: FACE_TEST_DIR says where it is.
     */
    @Test
    fun `reads the reference portrait like MediaPipe`() {
        val dir = System.getenv("FACE_TEST_DIR")
        assumeNotNull(dir)
        val box = FaceBox(0.34, 0.08, 0.65, 0.34)
        val reading = ModelFaceReader().read(load(File(dir, "portrait.jpg")), box)
        assertNotNull(reading)
        println(reading)
        assertEquals(1 - (0.263 + 0.297) / 2, reading!!.eyesOpen, 0.12)
        assertEquals((0.927 + 0.906) / 2, reading.smile, 0.12)
    }

    private fun load(file: File): Raster =
        ImageIO.read(file).let { Raster(it.width, it.height, it.getRGB(0, 0, it.width, it.height, null, 0, it.width)) }
}
