package dev.caraalink.web

/**
 * The only wire between the dashboard and the presentation that is actually on the car's screen.
 * Both live in this process, so a plain object is enough -- no binder, no broadcast, no service.
 *
 * There used to be an *automatic* request here as well: Android Auto asked for our media list and
 * the pane opened by itself, which on a real unit reopened the TV pane four times after it had been
 * closed. Those media entries are gone now -- Android Auto lists every media browser it can find and
 * they could not be hidden while they existed -- so every request comes from the driver: the dock,
 * or the test button in Settings.
 */
object WebLauncherBus {

    @Volatile
    private var open: ((WebTarget) -> Unit)? = null

    @Volatile
    private var reloadPane: (() -> Unit)? = null

    /** Chosen before a car session existed; delivered as soon as one attaches. */
    @Volatile
    private var pending: WebTarget? = null

    fun attach(onOpen: (WebTarget) -> Unit, onReload: () -> Unit) {
        open = onOpen
        reloadPane = onReload
        pending?.let {
            pending = null
            onOpen(it)
        }
    }

    fun detach() {
        open = null
        reloadPane = null
    }

    /** The driver chose this. Always honoured. */
    fun request(target: WebTarget) {
        val handler = open
        if (handler == null) pending = target else handler(target)
    }

    /** A sign-in or cookie import happened on the phone; the pane on the car should see it. */
    fun reload() {
        reloadPane?.invoke()
    }
}
