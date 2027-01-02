@file:Suppress("PackageDirectoryMismatch", "unused", "UNUSED_PARAMETER")

package com.google.android.datatransport.runtime

import android.content.Context
import com.google.android.datatransport.Encoding
import com.google.android.datatransport.Event
import com.google.android.datatransport.Transformer
import com.google.android.datatransport.Transport
import com.google.android.datatransport.TransportFactory
import com.google.android.datatransport.TransportScheduleCallback

/*
 * MediaPipe reports how it is used to Google, through a library that this app leaves out. The library's
 * place is taken by these classes, which accept every report and forget it. Written for this project.
 */

interface Destination

class TransportRuntime private constructor() {
    fun newFactory(destination: Destination?): TransportFactory = Nowhere

    companion object {
        private val instance = TransportRuntime()

        @JvmStatic
        fun initialize(context: Context?) = Unit

        @JvmStatic
        fun getInstance(): TransportRuntime = instance
    }
}

private object Nowhere : TransportFactory {
    @Deprecated("Part of the interface")
    override fun <T> getTransport(name: String?, type: Class<T>?, transformer: Transformer<T, ByteArray>?): Transport<T> = Silence()
    override fun <T> getTransport(name: String?, type: Class<T>?, encoding: Encoding?, transformer: Transformer<T, ByteArray>?): Transport<T> = Silence()
}

private class Silence<T> : Transport<T> {
    override fun send(event: Event<T>?) = Unit
    override fun schedule(event: Event<T>?, callback: TransportScheduleCallback?) {
        callback?.onSchedule(null)
    }
}
