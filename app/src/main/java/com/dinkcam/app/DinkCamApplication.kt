package com.dinkcam.app

import android.app.Application
import android.content.Context
import com.dinkcam.app.data.local.AppDatabase
import com.dinkcam.app.data.local.RecordingUploadWorker
import com.dinkcam.app.data.network.PersistentCookieJar
import com.dinkcam.app.data.network.PickleCamApiClient

class DinkCamApplication : Application() {

    lateinit var cookieJar: PersistentCookieJar
        private set

    lateinit var apiClient: PickleCamApiClient
        private set

    lateinit var database: AppDatabase
        private set

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedBaseUrl = prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL

        cookieJar = PersistentCookieJar(this)
        apiClient = PickleCamApiClient(cookieJar, savedBaseUrl)
        database = AppDatabase.getInstance(this)

        // Automatically resume any pending offline match uploads when network is available
        RecordingUploadWorker.enqueueSync(this)
    }

    fun saveServerUrl(newUrl: String): String {
        val normalized = PickleCamApiClient.normalizeBaseUrl(newUrl)
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SERVER_URL, normalized)
            .commit()
        apiClient.updateBaseUrl(normalized)
        return normalized
    }

    companion object {
        const val PREFS_NAME = "dinkcam_app_prefs"
        const val KEY_SERVER_URL = "server_base_url"
        // Default points to host machine's Laravel server on Android Emulator; editable on Login & Settings screens
        const val DEFAULT_SERVER_URL = "http://10.0.2.2:8000"
    }
}
