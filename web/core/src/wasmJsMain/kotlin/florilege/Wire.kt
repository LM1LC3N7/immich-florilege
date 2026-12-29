package co.milcent.florilege

import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Selection
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// What the page and its worker tell each other: the screens must not wait for the comparisons, so these are done apart.

/** From the page. */
@Serializable
sealed interface Request {
    /** Starts, or starts again from the beginning. */
    @Serializable
    class Search(
        /** Told again with each news: those of an earlier search may still be on their way. */
        val number: Int,
        val origin: String,
        val key: String,
        val userId: String,
        val order: Order,
        val selection: Selection? = null,
        val answered: Set<String> = emptySet(),
    ) : Request

    /** Enough series are ready, or more are needed. */
    @Serializable
    class Rest(
        val isHungry: Boolean,
    ) : Request

    /** Answered since the start. */
    @Serializable
    class Answered(
        val ids: Set<String>,
    ) : Request
}

/** From the worker. */
@Serializable
sealed interface News {
    @Serializable
    class Found(
        val number: Int,
        val scenes: List<WaitingScene>,
        val looked: Int,
        val times: Times,
    ) : News

    @Serializable
    class Finished(
        val number: Int,
        val times: Times,
    ) : News

    /** [isRefused]: the key is good no more. */
    @Serializable
    class Lost(
        val number: Int,
        val isRefused: Boolean,
        val cause: String,
    ) : News

    /** This browser reads the calculations one by one instead of compiling them: a hundred times slower. */
    @Serializable
    data object Slow : News

    /** See [Door]. */
    @Serializable
    data object Closed : News
}

/** What the trial is for: how long a phone takes. In milliseconds, added up. */
@Serializable
data class Times(
    val photos: Int = 0,
    val download: Double = 0.0,
    val decode: Double = 0.0,
    /** With what the engine does with each photo, but the faces. */
    val measure: Double = 0.0,
    val faces: Int = 0,
    val faceTime: Double = 0.0,
    val first: Double? = null,
    val total: Double = 0.0,
)

val WIRE = Json { ignoreUnknownKeys = true }
