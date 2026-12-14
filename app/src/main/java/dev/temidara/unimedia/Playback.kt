package dev.temidara.unimedia

/** The system list is already in priority order. Prefer the current player on ties. */
enum class Transport { PLAYING, BUFFERING, PAUSED, INACTIVE }

fun <T> choosePlayer(
    players: List<T>,
    preferred: T?,
    state: (T) -> Transport,
): T? = players
    .map { it to state(it) }
    .filter { it.second != Transport.INACTIVE }
    .minWithOrNull(compareBy({ it.second.ordinal }, { it.first != preferred }))
    ?.first

enum class Control { PREVIOUS, TOGGLE, NEXT }
