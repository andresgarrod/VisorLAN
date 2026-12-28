package com.example

import android.app.Application

/**
 * Clase Application de VisorLAN que inicializa el contenedor único de dependencias.
 */
class VisorLanApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
