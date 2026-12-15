package com.reamicro.fix.core

/** Only a new installation or its unacknowledged result creates an automatic announcement. */
internal object HostScanAnnouncement {
    fun pending(current: HostScanUpdateStamp, updateDetected: Boolean,
        unacknowledged: HostScanUpdateStamp?): Boolean =
        updateDetected || current == unacknowledged
}
