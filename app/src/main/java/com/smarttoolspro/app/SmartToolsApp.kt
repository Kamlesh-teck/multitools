package com.smarttoolspro.app

import android.app.Application
import com.smarttoolspro.app.core.data.SettingsRepository
import com.smarttoolspro.app.core.data.SmartToolsDatabase
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class SmartToolsApp : Application() {

    val database: SmartToolsDatabase by lazy {
        SmartToolsDatabase.getInstance(this)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(this)
    }

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
    }
}
