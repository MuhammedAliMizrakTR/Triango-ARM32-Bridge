package com.triango.mualiy.larp.arm

import android.app.Application
import com.triango.mualiy.larp.arm.core.AppGraph

class TriangoApp : Application() {

    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}
