package com.lagradost.cloudstream3.plugins

import android.app.Activity
import android.content.Context
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi

/**
 * Compile-time stand-in for the host-provided Plugin base class (the library
 * artifact does not include it; the app supplies it at runtime, parent-first).
 * Signatures mirror the host stub exactly so classes link against the host's.
 */
open class Plugin {
    private val _registeredMainAPIs = mutableListOf<MainAPI>()
    private val _registeredExtractorAPIs = mutableListOf<ExtractorApi>()

    val registeredMainAPIs: List<MainAPI> get() = _registeredMainAPIs
    val registeredExtractorAPIs: List<ExtractorApi> get() = _registeredExtractorAPIs

    var openSettings: ((Context) -> Unit)? = null
    var filename: String? = null

    open fun load() {}

    open fun load(activity: Activity?) {
        load()
    }

    fun registerMainAPI(element: MainAPI) {
        _registeredMainAPIs.add(element)
    }

    fun registerExtractorAPI(element: ExtractorApi) {
        _registeredExtractorAPIs.add(element)
    }

    open fun load(context: Context) {
        load(context as? Activity)
    }
}
