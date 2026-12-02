package com.bileneret.cycletracker.data

import android.content.Context
import android.content.Intent
import android.util.Log
import com.bileneret.cycletracker.data.local.CycleDatabase
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlin.coroutines.CoroutineContext

/**
 * Єдиний контрольований CoroutineScope і потокобезпечний контейнер синглтонів рівня процесу застосунку.
 * Використовується для фонових операцій, які не повинні перериватися під час знищення UI-компонентів,
 * а також для запобігання дублюванню FirebaseRepositoryImpl під час зміни конфігурації екрана
 * і розриву циклічних залежностей між фоновими сервісами/віджетами та MainActivity.
 */
object AppCoroutineScope : CoroutineScope {
    private const val TAG = "AppCoroutineScope"

    /** Кореневий Job процесу; account-scoped робота живе в його дочірньому Job. */
    private val rootJob = SupervisorJob()

    /**
     * 3A-31: робота, запущена від імені поточного акаунта, скасовується під час зміни користувача.
     * Сам Job залишається активним, тому нові задачі після зміни сесії стартують нормально.
     */
    private val accountJob = SupervisorJob(rootJob)

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught exception in AppCoroutineScope", throwable)
    }

    override val coroutineContext: CoroutineContext = accountJob + Dispatchers.IO + exceptionHandler

    const val EXTRA_NAVIGATE_TO = "NAVIGATE_TO"
    const val NAV_TARGET_DETAILED_LOG = "DETAILED_LOG"
    private const val MAIN_ACTIVITY_CLASS_NAME = "com.bileneret.cycletracker.MainActivity"

    @Volatile
    private var sharedSessionManager: SessionManager? = null

    @Volatile
    private var sharedSettingsManager: SettingsManager? = null

    @Volatile
    private var sharedRepository: FirebaseRepositoryImpl? = null

    /**
     * Скасовує фонові задачі попереднього користувача (sync, listeners, sendBeacon тощо).
     * Викликати під час signOut / зміни uid / видалення акаунта.
     */
    fun cancelAccountScopedWork() {
        accountJob.cancelChildren()
    }

    fun getSessionManager(context: Context): SessionManager {
        return sharedSessionManager ?: synchronized(this) {
            sharedSessionManager ?: SessionManager(
                context = context.applicationContext,
                // Один SettingsManager на процес: без дублювання DataStore-обгорток.
                settingsManager = getSettingsManager(context.applicationContext)
            ).also {
                sharedSessionManager = it
            }
        }
    }

    fun getSettingsManager(context: Context): SettingsManager {
        return sharedSettingsManager ?: synchronized(this) {
            sharedSettingsManager ?: SettingsManager(context.applicationContext).also {
                sharedSettingsManager = it
            }
        }
    }

    fun getRepository(context: Context): FirebaseRepositoryImpl {
        return sharedRepository ?: synchronized(this) {
            val appCtx = context.applicationContext
            val dao = CycleDatabase.getDatabase(appCtx).cycleDao()
            val sm = getSessionManager(appCtx)
            sharedRepository ?: FirebaseRepositoryImpl(appCtx, cycleDao = dao, sessionManager = sm).also {
                sharedRepository = it
            }
        }
    }

    /**
     * Створює Intent для запуску головної Activity без прямої циклічної залежності
     * фонових пакетів (services, widget) від UI-класу MainActivity.
     */
    fun createMainActivityIntent(context: Context): Intent {
        return Intent().setClassName(context, MAIN_ACTIVITY_CLASS_NAME)
    }
}
