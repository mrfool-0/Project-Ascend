package com.ascend.app

import android.app.Application
import com.ascend.app.core.database.AscendDatabase
import com.ascend.app.core.datastore.UserPreferences
import com.ascend.app.cloud.GoogleProgressService
import com.google.firebase.FirebaseApp

class AscendApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // USER_PRESENT is a protected broadcast. SystemUI can run under a separate UID,
        // so NOT_EXPORTED silently loses unlocks. Keep this filter limited to this one action.
        androidx.core.content.ContextCompat.registerReceiver(this, com.ascend.app.core.notifications.WakeReceiver(),
            android.content.IntentFilter(android.content.Intent.ACTION_USER_PRESENT), androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        if (FirebaseApp.initializeApp(this) != null) {
            AppCheckConfigurator.install()
        }
    }

    val database by lazy { AscendDatabase.create(this) }
    val preferences by lazy { UserPreferences(this) }
    val cloudProgress by lazy { GoogleProgressService(this) }
    val repository by lazy { AscendRepository(database, preferences, cloudProgress, AndroidConversation()) }
}
