package crow.evilo.ui

/** One completed hardware Back press; repeats, cancellation and lost foreground do not navigate. */
class EviloBackKeyState {
    private var pressed = false

    fun onDown(repeatCount: Int) {
        if (repeatCount == 0) pressed = true
    }

    fun onUp(canceled: Boolean): Boolean {
        val completed = pressed && !canceled
        pressed = false
        return completed
    }

    fun cancel() {
        pressed = false
    }
}
