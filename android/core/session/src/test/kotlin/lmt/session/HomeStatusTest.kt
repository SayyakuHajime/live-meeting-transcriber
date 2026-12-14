package lmt.session

import kotlin.test.Test
import kotlin.test.assertEquals

class HomeStatusTest {
    private fun s(c: Connection, engine: String = "", rec: Boolean = false, tooNew: Boolean = false) =
        SessionState(connection = c, engineStatus = engine, recording = rec, protocolTooNew = tooNew)

    @Test fun everyStateHasOneAnswer() {
        assertEquals(HomeStatus.NotPaired, homeStatus(false, false, s(Connection.Connected, "ready")))
        assertEquals(HomeStatus.AuthLost, homeStatus(true, true, s(Connection.Connected, "ready")))
        assertEquals(HomeStatus.AuthLost, homeStatus(true, false, s(Connection.Unauthorized)))
        assertEquals(HomeStatus.Connecting, homeStatus(true, false, s(Connection.Connecting)))
        assertEquals(HomeStatus.Unreachable, homeStatus(true, false, s(Connection.Disconnected)))
        assertEquals(HomeStatus.TooNew, homeStatus(true, false, s(Connection.Connected, tooNew = true)))
        assertEquals(HomeStatus.Recording, homeStatus(true, false, s(Connection.Connected, "ready", rec = true)))
        assertEquals(HomeStatus.Ready, homeStatus(true, false, s(Connection.Connected, "ready")))
        assertEquals(HomeStatus.EngineError, homeStatus(true, false, s(Connection.Connected, "error")))
        assertEquals(HomeStatus.EngineLoading, homeStatus(true, false, s(Connection.Connected, "starting")))
        assertEquals(HomeStatus.EngineOff, homeStatus(true, false, s(Connection.Connected, "stopped")))
        assertEquals(HomeStatus.EngineLoading, homeStatus(true, false, s(Connection.Connected, "")))
    }
}
