@file:Suppress("PackageDirectoryMismatch", "unused")

package com.google.android.datatransport.cct

import com.google.android.datatransport.runtime.Destination

/** Stands in for Google's address. See NothingIsSent.kt. */
class CCTDestination private constructor() : Destination {
    companion object {
        @JvmField
        val INSTANCE = CCTDestination()
    }
}
