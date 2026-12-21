package id.pulzzstore.asistenjp.core

object ServiceState {
    @Volatile var statusText: String = "Siaga"
    @Volatile var currentChatName: String = ""
    @Volatile var isResting: Boolean = false
    @Volatile var isOverlayVisible: Boolean = false
    @Volatile var batchAdminsDone: Int = 0
    @Volatile var sessionStartedAtMs: Long = 0L
    @Volatile var restEndsAtMs: Long = 0L
    @Volatile var nextAllowedActionAtMs: Long = 0L
    @Volatile var emergencyReason: String = ""

    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        synchronized(listeners) { listeners.add(listener) }
    }

    fun removeListener(listener: () -> Unit) {
        synchronized(listeners) { listeners.remove(listener) }
    }

    fun notifyChanged() {
        val snapshot = synchronized(listeners) { listeners.toList() }
        snapshot.forEach { it.invoke() }
    }
}
