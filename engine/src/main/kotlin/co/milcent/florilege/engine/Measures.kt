package co.milcent.florilege.engine

/** All that the pixels of a photo tell. */
class Measures(
    val fingerprint: Fingerprint,
    val quality: Quality,
    val composition: Composition,
    val isPaper: Boolean,
) {
    companion object {
        /** The same as asking each one, in a single reading of the picture. */
        fun of(image: Raster): Measures {
            val grids = Grids(image)
            val fingerprint = Fingerprint.ask(grids)
            val quality = Quality.ask(grids)
            val composition = Composition.ask(grids)
            val isPaper = Paper.ask(grids)
            grids.read()
            return Measures(fingerprint(), quality(), composition(), isPaper())
        }
    }
}
