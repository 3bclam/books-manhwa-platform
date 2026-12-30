package com.booksmanhwa.platform

import android.app.Application

class BooksManhwaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
