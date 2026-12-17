package com.mobyle.nanquim.data.update

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.requestAppUpdateInfo
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.mobyle.nanquim.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Google Play in-app updates. A new version is offered as a flexible update, and [downloaded] then asks to restart.
 * Below `min_version_code` in Firebase Remote Config, or with Play's highest update priority, the update is immediate
 * and [required] blocks the gallery. Without Play, Firebase or a network nothing is asked.
 */
class AppUpdates(
    private val manager: AppUpdateManager,
    private val preferences: SharedPreferences,
    private val versionCode: Int = BuildConfig.VERSION_CODE,
    private val minimumVersionCode: suspend () -> Long,
) {
    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null

    private var flowType: Int? = null

    private var flowVersionCode = 0

    private var flexibleAsked = false

    private var immediateClosed = false

    var required: Boolean by mutableStateOf(false)
        private set

    var downloaded: Boolean by mutableStateOf(false)
        private set

    private val installListener =
        InstallStateUpdatedListener { state ->
            if (state.installStatus() == InstallStatus.DOWNLOADED) downloaded = true
        }

    fun attach(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        this.launcher = launcher
        manager.registerListener(installListener)
    }

    fun detach() {
        launcher = null
        manager.unregisterListener(installListener)
    }

    /** Only called with the gallery showing, so an update never interrupts a drawing. */
    suspend fun check() {
        val info = runCatching { manager.requestAppUpdateInfo() }.getOrNull() ?: return
        if (info.installStatus() == InstallStatus.DOWNLOADED) {
            downloaded = true
            return
        }
        val availability = info.updateAvailability()
        val inProgress = availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
        val available = availability == UpdateAvailability.UPDATE_AVAILABLE
        if (!available && !inProgress) {
            required = false
            return
        }
        val mustUpdate = inProgress || info.updatePriority() >= HIGHEST_PRIORITY || versionCode < minimumVersionCode()
        if (mustUpdate && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
            required = true
            if (!immediateClosed) start(info, AppUpdateType.IMMEDIATE)
            return
        }
        val installing = info.installStatus() in listOf(InstallStatus.PENDING, InstallStatus.DOWNLOADING, InstallStatus.INSTALLING)
        val declined = preferences.getInt(KEY_DECLINED_VERSION_CODE, 0) >= info.availableVersionCode()
        if (available && !installing && !declined && !flexibleAsked && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) {
            flexibleAsked = true
            start(info, AppUpdateType.FLEXIBLE)
        }
    }

    /** False when Play cannot show its update screen, and the store listing has to be opened instead. */
    suspend fun updateNow(): Boolean {
        val info = runCatching { manager.requestAppUpdateInfo() }.getOrNull() ?: return false
        return info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) && start(info, AppUpdateType.IMMEDIATE)
    }

    fun onFlowResult(resultCode: Int) {
        val type = flowType ?: return
        flowType = null
        if (resultCode != Activity.RESULT_CANCELED) return
        when (type) {
            AppUpdateType.IMMEDIATE -> immediateClosed = true
            AppUpdateType.FLEXIBLE -> preferences.edit { putInt(KEY_DECLINED_VERSION_CODE, flowVersionCode) }
        }
    }

    fun restart() {
        downloaded = false
        manager.completeUpdate()
    }

    fun postponeRestart() {
        downloaded = false
    }

    private fun start(
        info: AppUpdateInfo,
        type: Int,
    ): Boolean {
        val launcher = launcher ?: return false
        val started =
            runCatching { manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(type).build()) }.getOrDefault(false)
        if (started) {
            flowType = type
            flowVersionCode = info.availableVersionCode()
        }
        return started
    }

    companion object {
        const val PREFERENCES_NAME = "updates"
        private const val KEY_DECLINED_VERSION_CODE = "declinedVersionCode"
        private const val KEY_MINIMUM_VERSION_CODE = "min_version_code"
        private const val HIGHEST_PRIORITY = 5
        private const val FETCH_TIMEOUT_MILLIS = 5_000L

        fun create(context: Context): AppUpdates {
            val remoteConfig =
                if (FirebaseApp.getApps(context).isEmpty()) {
                    null
                } else {
                    FirebaseRemoteConfig.getInstance().apply { setDefaultsAsync(mapOf(KEY_MINIMUM_VERSION_CODE to 0L)) }
                }
            return AppUpdates(
                AppUpdateManagerFactory.create(context),
                context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
            ) { remoteConfig?.let { minimumVersionCodeOf(it) } ?: 0 }
        }

        private suspend fun minimumVersionCodeOf(config: FirebaseRemoteConfig): Long {
            withTimeoutOrNull(FETCH_TIMEOUT_MILLIS) {
                suspendCancellableCoroutine { continuation ->
                    config.fetchAndActivate().addOnCompleteListener { continuation.resumeWith(Result.success(Unit)) }
                }
            }
            return config.getLong(KEY_MINIMUM_VERSION_CODE)
        }
    }
}
