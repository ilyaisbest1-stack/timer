package com.example.apptimer

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class AppTimerApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Канал для работы Foreground службы контроля
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Мониторинг времени (App Timer)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Используется для поддержания фоновой службы контроля лимитов времени"
            }

            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }

    companion object {
        const val CHANNEL_ID = "AppTimerServiceChannel"
    }
}