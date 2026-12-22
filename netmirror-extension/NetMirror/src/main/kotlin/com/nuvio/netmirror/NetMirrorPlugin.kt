package com.nuvio.netmirror

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
open class NetMirrorPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(NetMirrorProvider())
        registerMainAPI(NetMirrorPrimeProvider())
        registerMainAPI(NetMirrorHotstarProvider())
    }
}
