package com.uscbrowser.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class UscBrowserApplication : Application() {
    @javax.inject.Inject lateinit var filterLists: com.uscbrowser.app.feature.adblock.data.FilterListService

    override fun onCreate() {
        super.onCreate()
        filterLists.start()
    }
}
