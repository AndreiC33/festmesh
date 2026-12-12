package com.festmesh.ui.model

import kotlinx.coroutines.flow.update
import com.festmesh.map.Landmark
import com.festmesh.map.LandmarkType
import com.festmesh.model.PlaceCrowd
import com.festmesh.state.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * UI side of the crowd counts (AppState.crowd, model/Crowd.kt): a short history per place for the
 * trend arrow and the sparkline in the place card, and the words for how busy a place is.
 * Memory only: the last hour, at most one sample a minute per place.
 */
object Crowds {
    data class Sample(val at: Long, val people: Int)

    /** placeId -> samples, oldest first. */
    val history = MutableStateFlow<Map<String, List<Sample>>>(emptyMap())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            AppState.crowd.collect { now -> record(now, nowSeconds()) }
        }
    }

    // update {} (not value = ...): record() and backfill() run on different threads.
    private fun record(now: Map<String, PlaceCrowd>, at: Long) = history.update { old ->
        buildMap {
            for (id in old.keys + now.keys) {
                val list = old[id].orEmpty().filter { it.at >= at - KEEP_S }
                val people = now[id]?.phones ?: 0
                val last = list.lastOrNull()
                put(id, if (last != null && at - last.at < STEP_S) list.dropLast(1) + Sample(last.at, people) else list + Sample(at, people))
            }
        }.filterValues { list -> list.any { it.people > 0 } }
    }

    /** Adds older samples (the demo's last hour) in front of what's already recorded, atomically. */
    fun backfill(older: Map<String, List<Sample>>) = history.update { cur ->
        (cur.keys + older.keys).associateWith { id ->
            val now = cur[id].orEmpty()
            val firstNow = now.firstOrNull()?.at ?: Long.MAX_VALUE
            older[id].orEmpty().filter { it.at < firstNow } + now
        }
    }

    enum class Level(val label: String) { QUIET("Quiet"), LIVELY("Lively"), BUSY("Busy"), PACKED("Packed") }

    /**
     * How full a place is compared with what a place of its kind typically holds
     * (a stage packs thousands, a food stall a few dozen in its queue).
     */
    fun level(lm: Landmark, people: Int): Level {
        val full = people.toDouble() / capacity(lm.type)
        return when {
            full < 0.25 -> Level.QUIET
            full < 0.55 -> Level.LIVELY
            full < 0.85 -> Level.BUSY
            else -> Level.PACKED
        }
    }

    /** Rough "packed" headcount per kind of place, inside its zone circle (Venue.zoneRadiusM). */
    fun capacity(t: LandmarkType): Int = when (t) {
        LandmarkType.STAGE -> 2500
        LandmarkType.CAMPING -> 1500
        LandmarkType.MUSIC -> 600
        LandmarkType.ENTRANCE -> 400
        LandmarkType.BAR, LandmarkType.CHILL -> 300
        LandmarkType.EXPERIENCE -> 200
        LandmarkType.FOOD, LandmarkType.CAFE, LandmarkType.SPORT, LandmarkType.PARTNER -> 100
        LandmarkType.TOILETS, LandmarkType.FASHION, LandmarkType.SHOP -> 60
        LandmarkType.SERVICE, LandmarkType.OTHER -> 50
        LandmarkType.MEDIC -> 30
    }

    enum class Trend { RISING, FALLING, STEADY }

    /** Compared with about 10 minutes ago; ±15 % or less is steady. */
    fun trend(samples: List<Sample>): Trend {
        val last = samples.lastOrNull() ?: return Trend.STEADY
        val before = samples.lastOrNull { it.at <= last.at - 8 * 60 } ?: samples.firstOrNull() ?: return Trend.STEADY
        if (before === last || before.people == 0) return Trend.STEADY
        val change = (last.people - before.people).toDouble() / before.people
        return when {
            change > 0.15 -> Trend.RISING
            change < -0.15 -> Trend.FALLING
            else -> Trend.STEADY
        }
    }

    /** "≈ 12", "≈ 340", "≈ 1,200", "≈ 12k": estimates, so never more than 2 significant digits. */
    fun peopleLabel(n: Int): String {
        if (n < 20) return "≈ $n"
        val digits = log10(n.toDouble()).toInt() + 1
        val step = 10.0.pow(digits - 2)
        val rounded = ((n / step).roundToInt() * step).toInt()
        return if (rounded >= 10_000) "≈ ${rounded / 1000}k" else "≈ %,d".format(rounded)
    }

    private const val KEEP_S = 60 * 60L
    private const val STEP_S = 60L
}
