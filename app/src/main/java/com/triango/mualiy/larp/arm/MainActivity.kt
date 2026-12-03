package com.triango.mualiy.larp.arm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.triango.mualiy.larp.arm.ui.TriangoRoot
import com.triango.mualiy.larp.arm.ui.viewmodel.AppViewModel
import com.triango.mualiy.larp.arm.ui.theme.TriangoTheme

class MainActivity : ComponentActivity() {

    /** Set from the composition; used by [onResume] to resume setup. */
    private var appVm: AppViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val graph = (application as TriangoApp).graph
        val factory = viewModelFactory {
            initializer { AppViewModel(graph) }
        }

        setContent {
            val vm: AppViewModel = viewModel(factory = factory)
            appVm = vm
            val settings by vm.settings.collectAsStateWithLifecycle()
            TriangoTheme(settings = settings.settings) {
                TriangoRoot(viewModel = vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming back to the app (or starting it) continues an interrupted
        // setup by itself; nothing is left half installed.
        appVm?.autoResumeSetup()
    }
}
