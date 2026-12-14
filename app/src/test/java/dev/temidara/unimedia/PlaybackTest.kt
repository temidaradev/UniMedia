package dev.temidara.unimedia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackTest {
    private fun pick(vararg states: Transport, preferred: Int? = null) =
        choosePlayer(states.indices.toList(), preferred) { states[it] }

    @Test fun idlePlayersDoNotOwnTheWidget() {
        assertNull(pick())
        assertNull(pick(Transport.INACTIVE, preferred = 0))
    }

    @Test fun newPlaybackTakesOverFromPausedAndBufferingApps() {
        assertEquals(2, pick(Transport.PAUSED, Transport.BUFFERING, Transport.PLAYING, preferred = 0))
        assertEquals(1, pick(Transport.PAUSED, Transport.BUFFERING))
    }

    @Test fun keepCurrentPlayerOnTiesAndFallBackToSystemOrder() {
        assertEquals(1, pick(Transport.PLAYING, Transport.PLAYING, preferred = 1))
        assertEquals(0, pick(Transport.PAUSED, Transport.PAUSED, preferred = 9))
    }
}
