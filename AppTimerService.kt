package com.example.apptimer

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.*

class AppTimerService : Service() {

    private val tag = "AppTimerService"
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefsHelper: PreferencesHelper
    
    // Статистика использования приложений СЕГОДНЯ в миллисекундах: [PackageName -> TimeInMs]
    private val appUsageToday = mutableMapOf<String, Long>()
    
    private var lastPollTime = System.currentTimeMillis()

    // Задача постоянного фонового опроса
    private val monitorRunnable = object : Runnable {
        override fun run() {
            checkMidnightReset()
            monitorUsage()
            // Опрашиваем систему каждые 5 секунд для мгновенной блокировки
            handler.postDelayed(this, 5000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefsHelper = PreferencesHelper(this)
        lastPollTime = System.currentTimeMillis()
        
        // Сбросить счетчик, если наступил новый день
        checkMidnightReset()
        
        // Запустить цикл мониторинга
        handler.post(monitorRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, createNotification())
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(monitorRunnable)
        super.onDestroy()
    }

    // Полночь: Сброс накопленного счетчика
    private fun checkMidnightReset() {
        val currentDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val lastReset = prefsHelper.getLastResetDate()
        
        if (lastReset == null) {
            prefsHelper.setLastResetDate(currentDateStr)
        } else if (lastReset != currentDateStr) {
            // Наступила полноть! Сбрасываем сегодняшнюю память использования
            appUsageToday.clear()
            prefsHelper.setLastResetDate(currentDateStr)
            Log.d(tag, "Полночный сброс таймеров приложений выполнен: $currentDateStr")
        }
    }

    private fun monitorUsage() {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return
        val now = System.currentTimeMillis()
        
        // Замеряем события пользователя от начала дня до текущего момента
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startTime = calendar.timeInMillis

        val events = usm.queryEvents(startTime, now)
        val event = UsageEvents.Event()
        
        val lastEventMap = mutableMapOf<String, Long>() // [PackageName -> LastEventTime]
        val activeApps = mutableSetOf<String>()
        
        // Расчет продолжительности на основе сессий открытия/закрытия
        // Мы отслеживаем ACTIVITY_RESUMED (открытие) и ACTIVITY_PAUSED (закрытие)
        val usageCalculator = mutableMapOf<String, Long>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName
            val eventType = event.eventType
            val time = event.timeStamp

            if (eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                lastEventMap[pkg] = time
                activeApps.add(pkg)
            } else if (eventType == UsageEvents.Event.ACTIVITY_PAUSED || eventType == UsageEvents.Event.ACTIVITY_STOPPED) {
                val lastResume = lastEventMap[pkg]
                if (lastResume != null) {
                    val duration = time - lastResume
                    val prevTotal = usageCalculator[pkg] ?: 0L
                    usageCalculator[pkg] = prevTotal + duration
                    lastEventMap.remove(pkg)
                }
                activeApps.remove(pkg)
            }
        }

        // Добавляем текущую запущенную сессию (если приложение активно прямо сейчас)
        for ((pkg, startTime) in lastEventMap) {
            val duration = now - startTime
            val prevTotal = usageCalculator[pkg] ?: 0L
            usageCalculator[pkg] = prevTotal + duration
        }

        // Обновляем текущее состояние счетчика в кумулятивной памяти
        appUsageToday.clear()
        appUsageToday.putAll(usageCalculator)

        // Получаем самое активное на данный момент (на переднем плане) приложение
        val foregroundApp = getForegroundApp(usm, now) ?: return
        
        // Проверяем лимиты для активного приложения
        val limitMap = prefsHelper.getAllLimits()
        val limitMinutes = limitMap[foregroundApp] ?: return // Если лимита нет - пропускаем

        val usageMs = appUsageToday[foregroundApp] ?: 0L
        val usageMinutes = (usageMs / 1000 / 60).toInt()

        Log.d(tag, "Активное приложение: $foregroundApp, Лимит: $limitMinutes мин, Использовано сегодня: $usageMinutes мин ($usageMs ms)")

        if (usageMinutes >= limitMinutes) {
            // Приложение превысило активность! Запускаем принудительный оверлей-экрана блокировки
            launchBlockActivity(foregroundApp)
        }
    }

    // Вспомогательный класс для точного определения текущей запущенной активности
    private fun getForegroundApp(usm: UsageStatsManager, now: System.currentTimeMillis): String? {
        var lastActivePkg: String? = null
        val events = usm.queryEvents(now - 15000, now) // замеряем последние 15 секунд
        val event = UsageEvents.Event()
        var latestTime = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                if (event.timeStamp > latestTime) {
                    lastActivePkg = event.packageName
                    latestTime = event.timeStamp
                }
            }
        }
        return lastActivePkg
    }

    private fun launchBlockActivity(blockedPackage: String) {
        val blockIntent = Intent(this, BlockActivity::class.java).apply {
            putExtra("blocked_package_name", blockedPackage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(blockIntent)
    }

    private fun createNotification(): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, AppTimerApplication.CHANNEL_ID)
            .setContentTitle("App Timer запущен")
            .setContentText("Контроль лимитов приложений работает в фоновом режиме")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 2026
    }
}