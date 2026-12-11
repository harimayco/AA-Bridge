package dev.caraalink.web

/**
 * The only wire between the Android Auto media entries and the presentation that is actually
 * on the car's screen. Both live in this process, so a plain object is enough -- no binder, no
 * broadcast, no service connection.
 *
 * A request can arrive before a session exists (the user can pick YouTube on the car before
 * Android Auto has finished connecting), so it waits as [pending] instead of being dropped.
 */
object WebLauncherBus {

    @Volatile
    private var open: ((WebTarget) -> Unit)? = null

    @Volatile
    private var close: (() -> Unit)? = null

    @Volatile
    private var pending: WebTarget? = null

    fun attach(onOpen: (WebTarget) -> Unit, onClose: () -> Unit) {
        open = onOpen
        close = onClose
        pending?.let {
            pending = null
            onOpen(it)
        }
    }

    fun detach() {
        open = null
        close = null
    }

    fun request(target: WebTarget) {
        val handler = open
        if (handler == null) pending = target else handler(target)
    }

    fun requestClose() {
        close?.invoke()
    }
}
