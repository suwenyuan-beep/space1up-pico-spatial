package com.yuha.picoretromuseum.platform

import android.app.Application
import android.content.Context
import com.pico.spatial.ui.foundation.dsl.launch
import com.yuha.picoretromuseum.mainApp
import com.yuha.picoretromuseum.state.MuseumController

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        controller(applicationContext)
        launch(::mainApp)
    }

    override fun onTerminate() {
        sharedController?.emulator?.release()
        sharedController?.audio?.close()
        sharedController = null
        super.onTerminate()
    }

    companion object {
        @Volatile
        private var sharedController: MuseumController? = null

        fun controller(context: Context): MuseumController =
            sharedController ?: synchronized(this) {
                sharedController ?: MuseumController(context.applicationContext).also { sharedController = it }
            }
    }
}
