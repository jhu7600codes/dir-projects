package app.rmc.engine

import android.content.Context
import app.rmc.macro.Gdr2
import app.rmc.macro.Macro
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

enum class Phase {
    IDLE, PREPARING, WAITING_TRIGGER, PLAYING, DEATH_TAP, WAITING_RESTART, CALIBRATING, DONE, ERROR;

    val busy get() = this != IDLE && this != DONE && this != ERROR
}

data class EngineState(
    val phase: Phase = Phase.IDLE,
    val attempt: Int = 0,
    val fakeDeaths: Int = 0,
    val message: String = "",
    val calibrating: Boolean = false,
)

/** shared between the ui and the service. the loaded macro lives here, copied to app storage */
object Engine {
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state

    @Volatile var macro: Macro? = null
        private set

    @Volatile var session: Session? = null

    /** where the overlay is on screen (l, t, r, b), so detection can ignore it */
    @Volatile var overlayRect: IntArray? = null

    fun set(f: (EngineState) -> EngineState) = _state.update(f)

    fun macroFile(ctx: Context) = File(ctx.filesDir, "macro.gdr2")

    /** parses [bytes]; on success keeps a copy so the macro survives restarts */
    fun loadMacro(ctx: Context, bytes: ByteArray): Macro {
        val m = Gdr2.parse(bytes)
        macroFile(ctx).writeBytes(bytes)
        macro = m
        return m
    }

    fun restoreMacro(ctx: Context) {
        if (macro != null) return
        val f = macroFile(ctx)
        if (f.exists()) macro = runCatching { Gdr2.parse(f.readBytes()) }.getOrNull()
    }
}
