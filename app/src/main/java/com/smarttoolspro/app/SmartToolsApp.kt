package com.smarttoolspro.app

import android.app.Application
import com.smarttoolspro.app.core.data.SettingsRepository
import com.smarttoolspro.app.core.data.SmartToolsDatabase
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class SmartToolsApp : Application() {

    lateinit var database: SmartToolsDatabase
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        database = SmartToolsDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
    }
}