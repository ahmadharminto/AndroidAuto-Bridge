package dev.caraalink.split

import dev.caraalink.video.CarScreen

/**
 * Whether Android Auto is being reconnected for a new split width. A re-fit only starts on a
 * session that is already streaming (stopping one mid-handshake wedges Android Auto's server),
 * and any screen other than Starting (the driver closed Android Auto, the server went away)
 * ends it, so Android Auto can always be reopened.
 */
class RefitFlag {
    @Volatile var active: Boolean = false
        private set

    fun begin(streaming: Boolean): Boolean {
        if (active || !streaming) return false
        active = true
        return true
    }

    /** Ends the re-fit when [screen] replaces Android Auto; true if one was running. */
    fun onScreen(screen: CarScreen): Boolean = screen != CarScreen.STARTING && end()

    /** True if a re-fit was running. */
    fun end(): Boolean {
        if (!active) return false
        active = false
        return true
    }
}
