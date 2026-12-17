package com.mobyle.nanquim.data.update

import android.app.Activity
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.google.android.play.core.install.model.AppUpdateType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppUpdatesTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("updates-test", Context.MODE_PRIVATE)
    private lateinit var play: FakeAppUpdateManager

    @Before
    fun setUp() {
        preferences.edit().clear().commit()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { play = FakeAppUpdateManager(context) }
    }

    private fun updates(minimumVersionCode: Long = 0) =
        AppUpdates(play, preferences, versionCode = CURRENT_VERSION) { minimumVersionCode }.also { it.attach(NoLauncher) }

    @Test
    fun aNewVersionIsOfferedAsAFlexibleUpdate() =
        runTest {
            play.setUpdateAvailable(CURRENT_VERSION + 1)
            val updates = updates()
            updates.check()
            assertTrue(play.isConfirmationDialogVisible)
            assertFalse(play.isImmediateFlowVisible)
            assertFalse(updates.required)
        }

    @Test
    fun aVersionBelowTheMinimumIsUpdatedImmediately() =
        runTest {
            play.setUpdateAvailable(CURRENT_VERSION + 1)
            val updates = updates(minimumVersionCode = CURRENT_VERSION + 1L)
            updates.check()
            assertTrue(play.isImmediateFlowVisible)
            assertTrue(updates.required)
        }

    @Test
    fun theHighestPriorityIsUpdatedImmediately() =
        runTest {
            play.setUpdateAvailable(CURRENT_VERSION + 1)
            play.setUpdatePriority(5)
            val updates = updates()
            updates.check()
            assertTrue(play.isImmediateFlowVisible)
            assertTrue(updates.required)
        }

    @Test
    fun nothingIsRequiredWithoutAnUpdateOnPlay() =
        runTest {
            play.setUpdateNotAvailable()
            val updates = updates(minimumVersionCode = CURRENT_VERSION + 1L)
            updates.check()
            assertFalse(play.isImmediateFlowVisible)
            assertFalse(updates.required)
        }

    @Test
    fun closingTheImmediateUpdateLeavesItToTheDialog() =
        runTest {
            play.setUpdateAvailable(CURRENT_VERSION + 1)
            val updates = updates(minimumVersionCode = CURRENT_VERSION + 1L)
            updates.check()
            play.userRejectsUpdate()
            updates.onFlowResult(Activity.RESULT_CANCELED)
            updates.check()
            assertFalse(play.isImmediateFlowVisible)
            assertTrue(updates.required)
            assertTrue(updates.updateNow())
            assertTrue(play.isImmediateFlowVisible)
        }

    @Test
    fun aDeclinedVersionIsNotOfferedAgain() =
        runTest {
            play.setUpdateAvailable(CURRENT_VERSION + 1)
            updates().apply {
                check()
                play.userRejectsUpdate()
                onFlowResult(Activity.RESULT_CANCELED)
            }
            updates().check()
            assertFalse(play.isConfirmationDialogVisible)
            play.setUpdateAvailable(CURRENT_VERSION + 2)
            updates().check()
            assertTrue(play.isConfirmationDialogVisible)
        }

    @Test
    fun aFinishedDownloadAsksToRestart() =
        runTest {
            play.setUpdateAvailable(CURRENT_VERSION + 1, AppUpdateType.FLEXIBLE)
            val updates = updates()
            updates.check()
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                play.userAcceptsUpdate()
                play.downloadStarts()
                play.downloadCompletes()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertTrue(updates.downloaded)
            updates.restart()
            assertTrue(play.isInstallSplashScreenVisible)
        }

    private object NoLauncher : ActivityResultLauncher<IntentSenderRequest>() {
        override fun launch(
            input: IntentSenderRequest,
            options: ActivityOptionsCompat?,
        ) = Unit

        override fun unregister() = Unit

        override val contract: ActivityResultContract<IntentSenderRequest, *> = ActivityResultContracts.StartIntentSenderForResult()
    }

    private companion object {
        const val CURRENT_VERSION = 10
    }
}
