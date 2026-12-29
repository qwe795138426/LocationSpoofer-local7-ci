package com.vincenthzr.locationspoofer.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedActionTest {
    @Test fun actualServiceAndSessionEvidenceOverrideOldFlag() {
        assertTrue(AppState().finishSessionRestore(true, true).isSpoofingActive)
        assertTrue(AppState().finishSessionRestore(true, false).canStartFixed)
        assertTrue(AppState().finishSessionRestore(null, false).canStartFixed)
        assertTrue(AppState().finishSessionRestore(false, true).canStopFixed)
        assertTrue(AppState(stopSyncPending = true).finishSessionRestore(false, false).canStartFixed)
    }
    @Test fun restoreNeverPromotesAPreferenceOrAnErrorToRunning() {
        for (saved in listOf(true, null)) {
            val state = AppState().finishSessionRestore(saved)
            assertFalse(state.isInitializing)
            assertFalse(state.isSpoofingActive)
            assertFalse(state.canStartFixed)
            assertTrue(state.canStopFixed)
        }
    }

    @Test fun cleanRestoreDoesNotRequireStopping() {
        val state = AppState().finishSessionRestore(false)
        assertFalse(state.isInitializing)
        assertFalse(state.showFixedStop)
        assertTrue(state.canStartFixed)
    }

    @Test fun lateRestoreDoesNotUndoNewOperations() {
        val stopped = AppState(isInitializing = false)
        assertTrue(stopped.finishSessionRestore(true) === stopped)
        val stopping = AppState(fixedAction = FixedAction.STOPPING)
        assertTrue(stopping.finishSessionRestore(false).isStoppingFixed)
        val running = AppState(isSpoofingActive = true)
        assertTrue(running.finishSessionRestore(false).isSpoofingActive)
    }

    @Test fun idleAllowsOnlyStart() {
        val state = AppState()
        assertTrue(state.canStartFixed)
        assertFalse(state.showFixedStop)
        assertFalse(state.canStopFixed)
    }

    @Test fun startingRejectsRepeatedClicks() {
        val state = AppState(fixedAction = FixedAction.STARTING)
        assertTrue(state.isSavingConfig)
        assertFalse(state.canStartFixed)
        assertFalse(state.canStopFixed)
    }

    @Test fun unconfirmedDoesNotClaimSuccessButAllowsStop() {
        val state = AppState(fixedAction = FixedAction.UNCONFIRMED)
        assertFalse(state.isSpoofingActive)
        assertFalse(state.isSavingConfig)
        assertFalse(state.canStartFixed)
        assertTrue(state.showFixedStop)
        assertTrue(state.canStopFixed)
    }

    @Test fun stoppingKeepsButtonVisibleButDisablesBothActions() {
        for (active in listOf(false, true)) {
            val state = AppState(isSpoofingActive = active, fixedAction = FixedAction.STOPPING)
            assertTrue(state.showFixedStop)
            assertTrue(state.isStoppingFixed)
            assertFalse(state.canStartFixed)
            assertFalse(state.canStopFixed)
        }
    }

    @Test fun activeAllowsOnlyStop() {
        val state = AppState(isSpoofingActive = true)
        assertFalse(state.canStartFixed)
        assertTrue(state.showFixedStop)
        assertTrue(state.canStopFixed)
    }
}
