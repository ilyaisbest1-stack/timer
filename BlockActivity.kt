package com.example.apptimer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

class BlockActivity : ComponentActivity() {

    private lateinit var prefsHelper: PreferencesHelper
    private var blockedPackage: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        prefsHelper = PreferencesHelper(this)
        blockedPackage = intent.getStringExtra("blocked_package_name") ?: ""

        // Настройка Overlay / Запуск поверх экрана блокировки и всех окон
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        // Блокируем поведение кнопки НАЗАД
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Игнорируем нажатие назад! Блокировку нельзя закрыть просто так.
                Toast.makeText(this@BlockActivity, "Время вышло! Приложение заблокировано.", Toast.LENGTH_SHORT).show()
            }
        })

        setContent {
            MaterialTheme {
                BlockScreen(
                    packageName = blockedPackage,
                    prefsHelper = prefsHelper,
                    onCloseApp = { exitToHomeScreen() }
                )
            }
        }
    }

    private fun exitToHomeScreen() {
        // Перенаправляем пользователя на лаунчер Android (домашний экран), симулируя закрытие приложения
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }
}

@Composable
fun BlockScreen(
    packageName: String,
    prefsHelper: PreferencesHelper,
    onCloseApp: () -> Unit
) {
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val pm = context.packageManager
    val appLabel = remember(packageName) {
        try {
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            packageName
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF1E1E2C) // Мощный, привлекающий внимание темный цвет
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Время вышло",
                tint = Color(0xFFFF5252),
                modifier = Modifier.size(96.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Время использования вышло",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Лимит работы приложения\n\"$appLabel\"\nна сегодня превышен. Пришло время отдохнуть от экрана!",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFC7C7D0),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Кнопка Закрыть Приложение (сворачивает его и возвращает на Home)
            Button(
                onClick = onCloseApp,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Text(
                    "Закрыть приложение",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Возможность для родителя / администратора обойти блокировку
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2C2C3E)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Родительский обход / Продление",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { 
                            passwordInput = it
                            passwordError = false
                        },
                        label = { Text("Введите пароль разблокировки", color = Color.Gray) },
                        isError = passwordError,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.Gray
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (passwordError) {
                        Text("Неверный пароль!", color = Color(0xFFFF5252), style = MaterialTheme.typography.paragraphHeaders() ?: MaterialTheme.typography.bodySmall)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Очистить лимит по паролю (+1 час к работе)
                        Button(
                            onClick = {
                                if (prefsHelper.checkMasterPassword(passwordInput)) {
                                    // Продлеваем лимит на +15 минут для активности
                                    val currentLimit = prefsHelper.getAppLimit(packageName).first
                                    prefsHelper.setAppLimitMinutes(packageName, currentLimit + 15, true)
                                    
                                    // Уведомляем сервис и закрываем окно блокировки
                                    val serviceIntent = Intent(context, AppTimerService::class.java)
                                    context.startService(serviceIntent)
                                    
                                    Toast.makeText(context, "Добавлено 15 минут времени", Toast.LENGTH_SHORT).show()
                                    // Закрываем BlockActivity, так как лимит повышен
                                    (context as? ComponentActivity)?.finish()
                                } else {
                                    passwordError = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Продлить +15м")
                        }

                        // Полностью удалить лимит по паролю
                        Button(
                            onClick = {
                                if (prefsHelper.checkMasterPassword(passwordInput)) {
                                    prefsHelper.setAppLimitMinutes(packageName, 0, false) // отключить таймер
                                    
                                    val serviceIntent = Intent(context, AppTimerService::class.java)
                                    context.startService(serviceIntent)
                                    
                                    Toast.makeText(context, "Лимит времени отключен", Toast.LENGTH_SHORT).show()
                                    (context as? ComponentActivity)?.finish()
                                } else {
                                    passwordError = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00BCD4)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Снять лимит")
                        }
                    }
                }
            }
        }
    }
}
fun MaterialTheme.typography.paragraphHeaders() : androidx.compose.ui.text.TextStyle? = null