package com.example

import android.app.Application
import com.example.core.database.BridgePhoneDatabase
import com.example.core.database.PreferencesRepository
import com.example.core.security.KeystoreSecretBox

class AppContainer(app: Application) {
    val database: BridgePhoneDatabase = BridgePhoneDatabase.getInstance(app)
    val preferences: PreferencesRepository = PreferencesRepository(app)
    val secretBox: KeystoreSecretBox = KeystoreSecretBox()
}

class BridgePhoneApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
