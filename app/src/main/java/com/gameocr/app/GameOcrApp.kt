package com.gameocr.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.gameocr.app.data.CrashRecorder
import com.gameocr.app.data.LogRepository
import com.gameocr.app.data.SettingsRepository
import com.gameocr.app.di.PrivateCleartextInterceptor
import com.gameocr.app.network.ScreenWakeNetworkRecovery
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber

@HiltAndroidApp
class GameOcrApp : Application(), Configuration.Provider {

    @Inject lateinit var logRepository: LogRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var cleartextInterceptor: PrivateCleartextInterceptor
    @Inject lateinit var screenWakeNetworkRecovery: ScreenWakeNetworkRecovery
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    /**
     * Application-scope 协程容器。Activity / Service 销毁不取消，可承接「Activity 提交任务后立刻 finish」
     * 这类不依赖宿主生命周期的后台工作（如 [com.gameocr.app.translate.ProcessTextTranslateActivity]
     * 在 ACTION_PROCESS_TEXT 回调里跑翻译 → 弹 overlay 卡片）。
     */
    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // 仅 debug 包 plant DebugTree。release 包不打 logcat —— 避免线上日志泄漏；
        // 用户能在 app 内日志页（LogRepository）看到 OCR / 翻译关键信息已经够诊断。
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        // 启动阶段任何非关键初始化失败都不能让应用直接崩溃。
        runCatching { CrashRecorder.install(this) }
        runCatching { CrashRecorder.loadPendingCrashes(this, logRepository) }
        runCatching { CrashRecorder.loadExitReasons(this, logRepository) }
        runCatching { screenWakeNetworkRecovery.start() }
        // 持续把脱敏后的 settings 快照塞给 CrashRecorder，crash 时同步读这个内存值即可，
        // 避免 crash handler 走 DataStore IO 二次 crash。
        appScope.launch {
            runCatching { settingsRepository.migratePlaintextSecretsIfNeeded() }
                .onSuccess { migrated ->
                    if (migrated > 0) {
                        Timber.i("Encrypted $migrated legacy settings values")
                    }
                }
                .onFailure { Timber.w(it, "Failed to migrate legacy settings secrets") }
            runCatching { settingsRepository.migrateTextOrientationAutoDetectDefaultOnIfNeeded() }
                .onSuccess { changed ->
                    if (changed) {
                        Timber.i("Enabled text orientation auto-detect for bundled orientation model default")
                    }
                }
                .onFailure { Timber.w(it, "Failed to migrate text orientation auto-detect default") }
            runCatching { settingsRepository.migrateRetiredMangaOcrAdvancedSettingsIfNeeded() }
                .onSuccess { changed ->
                    if (changed) {
                        Timber.i("Reset retired Manga OCR advanced settings to zero")
                    }
                }
                .onFailure { Timber.w(it, "Failed to reset retired Manga OCR advanced settings") }
            runCatching { settingsRepository.migrateMangaOcrDetectorToV6SmallIfNeeded() }
                .onSuccess { changed ->
                    if (changed) {
                        Timber.i("Migrated Manga OCR detector to PP-OCRv6 Small")
                    }
                }
                .onFailure { Timber.w(it, "Failed to migrate Manga OCR detector") }
            runCatching { settingsRepository.migrateDetectionThresholdsToModelDefaultsIfNeeded() }
                .onSuccess { changed ->
                    if (changed) {
                        Timber.i("Migrated legacy DBNet thresholds to model defaults")
                    }
                }
                .onFailure { Timber.w(it, "Failed to migrate DBNet thresholds") }
            runCatching {
                settingsRepository.settings.collect { settings ->
                    runCatching { logRepository.configureVerbose(settings.developerOptionsEnabled) }
                    runCatching {
                        CrashRecorder.updateSettingsSummary(CrashRecorder.formatSettings(settings))
                    }
                    runCatching {
                        cleartextInterceptor.allowedHosts = settings.cleartextAllowedHosts.toSet()
                    }
                }
            }.onFailure { Timber.w(it, "Settings collector stopped") }
        }
    }

    override fun onTerminate() {
        screenWakeNetworkRecovery.stop()
        appScope.cancel()
        super.onTerminate()
    }
}
