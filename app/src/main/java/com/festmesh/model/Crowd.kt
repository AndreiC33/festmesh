package com.festmesh.model

/**
 * How many people are at each place, festival-wide, without anyone's position leaving their phone.
 * Shared contract (agreed A + B, Dec 12): add-only. A's mesh code fills AppState.crowd; B's map
 * shows it in the place card (and the organiser dashboard can log it).
 *
 * Protocol: "anonymous zone sketches" (A builds the mesh side):
 *  - Zone: every phone maps its OWN position to at most one place with Venue.zoneOf(position)
 *    (map/Venue.kt): the nearest landmark whose zone circle contains it. Same function on every phone.
 *  - Anonymous id: a random 64-bit id, new every [CrowdProtocol.EPOCH_S]. Never derived from the
 *    name, senderId, crew key or device; never sent anywhere except inside a sketch.
 *  - Sketch: per zone, a HyperLogLog with [CrowdProtocol.HLL_REGISTERS] registers of the ids heard in
 *    the current epoch. A phone adds its own id to its own zone, and every ~30 s sends its non-empty
 *    sketches to its neighbours (epoch + list of (zone index, registers)). Merging is register-wise
 *    max, so sketches can be relayed, merged and re-sent in any order without counting anyone twice.
 *  - AppState.crowd[placeId].phones = HLL estimate of (current epoch ∪ previous epoch), so the
 *    number doesn't drop to zero when a new epoch starts.
 *
 * Privacy: a sketch only says "about N phones in zone Z". Not encrypted with a crew key (everyone
 * has to be able to read and merge it); it carries no names, positions or stable ids.
 */
data class PlaceCrowd(
    val placeId: String,   // Landmark.id from venue.json, e.g. "loc-B"
    val phones: Int,       // estimated distinct FestMesh phones in this place's zone
    val updatedAt: Long,   // unix seconds: newest data merged into this estimate
)

object CrowdProtocol {
    /** Anonymous ids are re-rolled this often (seconds). */
    const val EPOCH_S = 600L

    /** HyperLogLog registers per zone: 64 bytes, about ±13 % typical error. */
    const val HLL_REGISTERS = 64
}
