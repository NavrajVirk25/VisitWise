package ca.kpu.visitwise.data.remote

/** Stand-in for the phone's connection: online unless a test sets [online] to false. */
class FakeNetworkMonitor(var online: Boolean = true) : NetworkMonitor {

    override fun isOnline(): Boolean = online
}
