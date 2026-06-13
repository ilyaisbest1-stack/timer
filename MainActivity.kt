package com.example.apptimer

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap

class MainActivity : ComponentActivity() {

    private lateinit var prefsHelper: PreferencesHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefsHelper = PreferencesHelper(this)

        startTrackingService()

        setContent {
            MaterialTheme {
                AppTimerDashboard(
                    prefsHelper = prefsHelper,
                    onRequestUsagePermission = { checkUsageStatsPermission() },
                    onRequestOverlayPermission = { checkOverlayPermission() },
                    onRequestBatteryExemption = { requestBatteryOptimizationExemption() }
                )
            }
        }
    }

    private fun startTrackingService() {
        val serviceIntent = Intent(this, AppTimerService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    private fun checkUsageStatsPermission() {
        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        })
    }

    private fun checkOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }

    private fun requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            try {
                startActivity(intent)
            } catch (e: Exception) {
                // Некоторые вендоры не поддерживают прямой вызов диалога игнорирования батареи
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }
}

// Модель установленного приложения для UI
data class InstalledApp(
    val name: String,
    val packageName: String,
    val icon: android.graphics.drawable.Drawable,
    val limitMinutes: Int,
    val isEnabled: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTimerDashboard(
    prefsHelper: PreferencesHelper,
    onRequestUsagePermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestBatteryExemption: () -> Unit
) {
    val context = LocalContext.current
    var appsList by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var hasUsagePermission by remember { mutableStateOf(false) }
    var hasOverlayPermission by remember { mutableStateOf(false) }
    var isBatteryExempted by remember { mutableStateOf(false) }

    // Контроль создания / изменения под паролем
    var passwordPromptVisible by remember { mutableStateOf(false) }
    var passwordSetupVisible by remember { mutableStateOf(false) }
    var pendingActionApp by remember { mutableStateOf<InstalledApp?>(null) }
    var pendingMinutes by remember { mutableStateOf<Int?>(null) }
    var pendingEnableState by remember { mutableStateOf<Boolean?>(null) }

    // Загрузка состояния разрешений и списка приложений
    fun loadStatusAndApps() {
        hasUsagePermission = checkUsageStatsPermission(context)
        hasOverlayPermission = checkOverlayPermission(context)
        isBatteryExempted = checkBatteryOptimizationExemption(context)
        
        // Получение только запускаемых приложений (с Launcher Intent)
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
        val tempApps = resolveInfos.map { resolveInfo ->
            val packageName = resolveInfo.activityInfo.packageName
            val name = resolveInfo.loadLabel(pm).toString()
            val icon = resolveInfo.loadIcon(pm)
            val (limit, enabled) = prefsHelper.getAppLimit(packageName)
            InstalledApp(name, packageName, icon, limit, enabled)
        }.distinctBy { it.packageName }.sortedBy { it.name }
        
        appsList = tempApps
    }

    LaunchedEffect(Unit) {
        loadStatusAndApps()
        if (!prefsHelper.isPasswordSet()) {
            passwordSetupVisible = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("App Timer ⏱️", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                actions = {
                    IconButton(onClick = { loadStatusAndApps() }) {
                        Icon(Icons.Default.Settings, contentDescription = "Обновить")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Разделы разрешений
            PermissionsPanel(
                hasUsagePermission = hasUsagePermission,
                hasOverlayPermission = hasOverlayPermission,
                isBatteryExempted = isBatteryExempted,
                onRequestUsage = onRequestUsagePermission,
                onRequestOverlay = onRequestOverlayPermission,
                onRequestBattery = onRequestBatteryExemption
            )

            Text(
                text = "Лимиты времени приложений:",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary
            )

            if (appsList.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(appsList) { app ->
                        AppTimerRow(
                            app = app,
                            onLimitChangeAttempt = { newMinutes, newEnabled ->
                                if (prefsHelper.isPasswordSet()) {
                                    // Нужно подтвердить операцию паролем
                                    pendingActionApp = app
                                    pendingMinutes = newMinutes
                                    pendingEnableState = newEnabled
                                    passwordPromptVisible = true
                                } else {
                                    // Прямое сохранение, если пароль еще не настроен
                                    prefsHelper.setAppLimitMinutes(app.packageName, newMinutes, newEnabled)
                                    // Перезапустить сервис
                                    val serviceIntent = Intent(context, AppTimerService::class.java)
                                    context.startService(serviceIntent)
                                    loadStatusAndApps()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Экран начальной установки пароля
    if (passwordSetupVisible) {
        var newPass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { /* Нельзя отклонить при первой настройке */ },
            title = { Text("Установка мастер-пароля") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Установите пароль администратора. Изменения таймеров будут запрещены без него.")
                    OutlinedTextField(
                        value = newPass,
                        onValueChange = { newPass = it },
                        label = { Text("Введите пароль") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPass.isNotBlank()) {
                            prefsHelper.setMasterPassword(newPass)
                            passwordSetupVisible = false
                            Toast.makeText(context, "Пароль установлен успешно", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Пароль не может быть пустым!", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Сохранить")
                }
            }
        )
    }

    // Экран подтверждения ввода пароля для изменения таймера
    if (passwordPromptVisible) {
        var inputPass by remember { mutableStateOf("") }
        var isError by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                passwordPromptVisible = false
                inputPass = ""
                isError = false
            },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = "Защищено", color = MaterialTheme.colorScheme.error)
                    Text("Требуется пароль")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Введите пароль администратора для изменения лимитов")
                    OutlinedTextField(
                        value = inputPass,
                        onValueChange = { 
                            inputPass = it
                            isError = false
                        },
                        label = { Text("Пароль") },
                        isError = isError,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isError) {
                        Text("Неверный пароль!", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (prefsHelper.checkMasterPassword(inputPass)) {
                            val app = pendingActionApp
                            val min = pendingMinutes
                            val state = pendingEnableState
                            if (app != null && min != null && state != null) {
                                prefsHelper.setAppLimitMinutes(app.packageName, min, state)
                                // Перезапустить сервис, чтобы обновить лимиты
                                val serviceIntent = Intent(context, AppTimerService::class.java)
                                context.startService(serviceIntent)
                                loadStatusAndApps()
                            }
                            passwordPromptVisible = false
                            inputPass = ""
                        } else {
                            isError = true
                        }
                    }
                ) {
                    Text("Подтвердить")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    passwordPromptVisible = false
                    inputPass = ""
                }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
fun PermissionsPanel(
    hasUsagePermission: Boolean,
    hasOverlayPermission: Boolean,
    isBatteryExempted: Boolean,
    onRequestUsage: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestBattery: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Системные разрешения",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall
            )

            PermissionRow(
                title = "Доступ к статистике (Usage Stats)",
                isGranted = hasUsagePermission,
                onGrantClick = onRequestUsage
            )

            PermissionRow(
                title = "Поверх других окон (System Overlay)",
                isGranted = hasOverlayPermission,
                onGrantClick = onRequestOverlay
            )

            PermissionRow(
                title = "Игнорировать оптимизацию батареи",
                isGranted = isBatteryExempted,
                onGrantClick = onRequestBattery
            )
        }
    }
}

@Composable
fun PermissionRow(
    title: String,
    isGranted: Boolean,
    onGrantClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (isGranted) {
            Button(
                onClick = {},
                enabled = false,
                colors = ButtonDefaults.buttonColors(disabledContainerColor = Color(0xFF4CAF50), disabledContentColor = Color.White)
            ) {
                Text("Разрешено")
            }
        } else {
            Button(onClick = onGrantClick) {
                Text("Разрешить")
            }
        }
    }
}

@Composable
fun AppTimerRow(
    app: InstalledApp,
    onLimitChangeAttempt: (Int, Boolean) -> Unit
) {
    var minutesText by remember(app.limitMinutes) { mutableStateOf(if (app.limitMinutes == 0) "" else app.limitMinutes.toString()) }
    var active by remember(app.isEnabled) { mutableStateOf(app.isEnabled) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Иконка
            val bitmap = remember(app.icon) { app.icon.toBitmap().asImageBitmap() }
            Image(
                bitmap = bitmap,
                contentDescription = app.name,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
            )

            // Название приложения
            Column(modifier = Modifier.weight(1f)) {
                Text(app.name, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = Color.Gray, maxLines = 1)
            }

            // Поле ввода времени и переключатель
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { 
                        if (it.isEmpty() || it.all { char -> char.isDigit() }) {
                            minutesText = it
                        }
                    },
                    label = { Text("мин") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.width(68.dp)
                )

                Switch(
                    checked = active,
                    onCheckedChange = { isChecked ->
                        val minutes = minutesText.toIntOrNull() ?: 15
                        if (minutesText.isEmpty()) {
                            minutesText = minutes.toString()
                        }
                        active = isChecked
                        onLimitChangeAttempt(minutes, isChecked)
                    }
                )
            }
        }
    }
}

// Физические хелперы проверки системных разрешений
fun checkUsageStatsPermission(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        )
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        )
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

fun checkOverlayPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        Settings.canDrawOverlays(context)
    } else {
        true
    }
}

fun checkBatteryOptimizationExemption(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    } else {
        true
    }
}