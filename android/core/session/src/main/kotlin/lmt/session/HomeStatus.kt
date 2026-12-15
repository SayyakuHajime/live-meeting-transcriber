package lmt.session

/** What the home screen has to tell the user right now. One value, so every state has exactly one explanation. */
enum class HomeStatus { NotPaired, AuthLost, CertMismatch, Connecting, Unreachable, TooNew, EngineLoading, EngineOff, EngineError, Ready, Recording }

fun homeStatus(paired: Boolean, authLost: Boolean, s: SessionState, certMismatch: Boolean = false, standalone: Boolean = false): HomeStatus = when {
    !standalone && !paired -> HomeStatus.NotPaired
    !standalone && (certMismatch || s.connection == Connection.CertMismatch) -> HomeStatus.CertMismatch
    !standalone && (authLost || s.connection == Connection.Unauthorized) -> HomeStatus.AuthLost
    !standalone && s.connection == Connection.Connecting -> HomeStatus.Connecting
    !standalone && s.connection == Connection.Disconnected -> HomeStatus.Unreachable
    s.protocolTooNew -> HomeStatus.TooNew
    s.recording -> HomeStatus.Recording
    s.engineStatus == "ready" -> HomeStatus.Ready
    s.engineStatus == "error" -> HomeStatus.EngineError
    s.engineStatus == "starting" -> HomeStatus.EngineLoading
    s.engineStatus == "stopped" -> HomeStatus.EngineOff
    else -> if (standalone) HomeStatus.Ready else HomeStatus.EngineLoading
}

fun languageLabel(code: String): String = when (code) {
    "en-US", "en" -> "English"
    "ja-JP", "ja" -> "Japanese"
    "auto" -> "Auto-detect"
    "mix" -> "Indonesian · Japanese · English"
    "" -> ""
    else -> code
}
