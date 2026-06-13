package com.example.apptimer

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

class PreferencesHelper(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("app_timer_prefs", Context.MODE_PRIVATE)

    // Задать мастер-пароль
    fun setMasterPassword(password: String) {
        prefs.edit().putString("master_password", hashPassword(password)).apply()
    }

    // Проверить пароль
    fun checkMasterPassword(password: String): Boolean {
        val savedHash = prefs.getString("master_password", null)
        if (savedHash == null) return false // Если пароль еще не задан
        return savedHash == hashPassword(password)
    }

    fun isPasswordSet(): Boolean {
        return prefs.getString("master_password", null) != null
    }

    // Сохранить лимит для приложения (в минутах)
    fun setAppLimitMinutes(packageName: String, minutes: Int, enabled: Boolean) {
        val limitsJson = prefs.getString("app_limits", "{}") ?: "{}"
        try {
            val json = JSONObject(limitsJson)
            val appObj = JSONObject()
            appObj.put("limit", minutes)
            appObj.put("enabled", enabled)
            json.put(packageName, appObj)
            prefs.edit().putString("app_limits", json.toString()).apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Получить лимит для приложения. Возвращает Pair(лимит в мин, включен ли таймер)
    fun getAppLimit(packageName: String): Pair<Int, Boolean> {
        val limitsJson = prefs.getString("app_limits", "{}") ?: "{}"
        try {
            val json = JSONObject(limitsJson)
            if (json.has(packageName)) {
                val appObj = json.getJSONObject(packageName)
                return Pair(appObj.getInt("limit"), appObj.getBoolean("enabled"))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return Pair(0, false)
    }

    // Получить карту всех лимитированных пакетов
    fun getAllLimits(): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        val limitsJson = prefs.getString("app_limits", "{}") ?: "{}"
        try {
            val json = JSONObject(limitsJson)
            val keys = json.keys()
            while (keys.hasNext()) {
                val packageName = keys.next()
                val appObj = json.getJSONObject(packageName)
                if (appObj.getBoolean("enabled")) {
                    result[packageName] = appObj.getInt("limit")
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return result
    }

    // Сбросить лимит приложения
    fun removeAppLimit(packageName: String) {
        val limitsJson = prefs.getString("app_limits", "{}") ?: "{}"
        try {
            val json = JSONObject(limitsJson)
            if (json.has(packageName)) {
                json.remove(packageName)
                prefs.edit().putString("app_limits", json.toString()).apply()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Локальное время последнего сброса для отслеживания наступления полночи
    fun getLastResetDate(): String? {
        return prefs.getString("last_reset_date", null)
    }

    fun setLastResetDate(dateStr: String) {
        prefs.edit().putString("last_reset_date", dateStr).apply()
    }

    // Простой алгоритм хеширования пароля для безопасности
    private fun hashPassword(password: String): String {
        return try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(password.toByteArray(Charsets.UTF_8))
            hash.joinToString("") { String.format("%02x", it) }
        } catch (e: Exception) {
            password // Фолбек безопасности в случае ошибки
        }
    }
}