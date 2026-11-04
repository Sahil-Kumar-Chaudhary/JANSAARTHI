package com.example.jansaarthi

import android.app.Application
import com.example.jansaarthi.data.repository.SettingsRepository

class App : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var tokenManager: com.example.jansaarthi.data.local.TokenManager
        private set
        
    lateinit var authRepository: com.example.jansaarthi.data.repository.AuthRepository
        private set

    lateinit var ragRepository: com.example.jansaarthi.data.repository.RagRepository
        private set

    lateinit var schemeRepository: com.example.jansaarthi.data.repository.SchemeRepository
        private set

    lateinit var recommendationRepository: com.example.jansaarthi.data.repository.RecommendationRepository
        private set

    lateinit var savedSchemeRepository: com.example.jansaarthi.data.repository.SavedSchemeRepository
        private set

    lateinit var comparisonRepository: com.example.jansaarthi.data.repository.SchemeComparisonRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsRepository = SettingsRepository(this)
        
        // Initialize backend environment safely:
        // - Release builds ALWAYS route to Production HTTPS
        // - Debug builds default safely to Staging on physical devices (and Emulator on emulators)
        // - Controlled environment override is permitted only in debug builds via explicit selection
        com.example.jansaarthi.data.network.RetrofitClient.initEnvironment(this)

        tokenManager = com.example.jansaarthi.data.local.TokenManager(this)
        authRepository = com.example.jansaarthi.data.repository.AuthRepository(tokenManager)
        ragRepository = com.example.jansaarthi.data.repository.RagRepository()
        schemeRepository = com.example.jansaarthi.data.repository.SchemeRepository()
        recommendationRepository = com.example.jansaarthi.data.repository.RecommendationRepository(
            tokenProvider = { tokenManager.getToken() }
        )
        savedSchemeRepository = com.example.jansaarthi.data.repository.SavedSchemeRepository(
            tokenProvider = { tokenManager.getToken() }
        )
        comparisonRepository = com.example.jansaarthi.data.repository.SchemeComparisonRepository()
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
