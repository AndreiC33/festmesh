package com.festmesh.ui.model

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** How old a position is. Drives pin fading on the map and "not counted" in smart meet points. */
enum class Freshness { FRESH, AGING, STALE }

const val FRESH_SECONDS = 120L    // < 2 min: solid pin
const val STALE_SECONDS = 600L    // > 10 min: ghost pin, not used for meet-point suggestions

fun freshness(nowSec: Long, timestampSec: Long): Freshness {
    val age = nowSec - timestampSec
    return when {
        age < FRESH_SECONDS -> Freshness.FRESH
        age < STALE_SECONDS -> Freshness.AGING
        else -> Freshness.STALE
    }
}

/** "just now", "4 min ago", "2 h ago". Future timestamps (clock drift between phones) count as "just now". */
fun ageLabel(nowSec: Long, timestampSec: Long): String {
    val age = (nowSec - timestampSec).coerceAtLeast(0)
    return when {
        age < 60 -> "just now"
        age < 3600 -> "${age / 60} min ago"
        else -> "${age / 3600} h ago"
    }
}

/** hops = times the packet was relayed. 0 means it came straight from the sender's phone. */
fun hopsLabel(hops: Int): String = when (hops) {
    0 -> "direct"
    1 -> "1 hop"
    else -> "$hops hops"
}

fun initialOf(name: String): String = name.trim().firstOrNull()?.uppercase() ?: "?"

fun nowSeconds(): Long = System.currentTimeMillis() / 1000

/**
 * Current time in unix seconds, refreshed every [tickMillis], so "2 min ago" labels and pin
 * fading keep updating even when no new packets arrive.
 */
@Composable
fun rememberNowSeconds(tickMillis: Long = 15_000): Long {
    var now by remember { mutableLongStateOf(nowSeconds()) }
    LaunchedEffect(tickMillis) {
        while (true) {
            now = nowSeconds()
            delay(tickMillis)
        }
    }
    return now
}
