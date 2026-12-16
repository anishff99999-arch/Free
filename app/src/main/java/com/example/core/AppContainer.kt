package com.example.core

import android.content.Context
import com.example.ai.AiBrainRouter
import com.example.data.cloud.CloudSyncRepository
import com.example.data.datastore.SettingsDataStore
import com.example.data.local.NovaDatabase
import com.example.data.repository.NovaRepository
import com.example.network.WebSearchService
import com.example.phonecontrol.PhoneControlManager
import com.example.voice.VoiceInputManager
import com.example.voice.VoiceOutputManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val networkMonitor = NetworkMonitor(appContext)
    val settingsDataStore = SettingsDataStore(appContext)
    val database = NovaDatabase.getInstance(appContext)
    val cloudSyncRepository = CloudSyncRepository(appContext)
    val repository = NovaRepository(database.novaDao(), cloudSyncRepository)
    val webSearchService = WebSearchService(networkMonitor)
    val aiBrainRouter = AiBrainRouter(networkMonitor, webSearchService)
    val voiceInputManager = VoiceInputManager(appContext)
    val voiceOutputManager = VoiceOutputManager(appContext)
    val phoneControlManager = PhoneControlManager(appContext)

    companion object {
        @Volatile
        private var INSTANCE: AppContainer? = null

        fun getInstance(context: Context): AppContainer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppContainer(context).also { INSTANCE = it }
            }
        }
    }
}
