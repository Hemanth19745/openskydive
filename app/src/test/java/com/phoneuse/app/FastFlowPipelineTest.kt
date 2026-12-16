package com.phoneuse.app

import com.phoneuse.assist.shouldListenOnOpen
import com.phoneuse.model.ModelOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FastFlowPipelineTest {
    @Test
    fun fastFlowOptionsForcesLowLatencyDefaults() {
        val base = ModelOptions("gpt-6.2-sol", fast = false, effort = "high", webSearch = true, verbosity = "high")
        assertEquals(base, fastFlowOptions(base, fastFlow = false))

        val fast = fastFlowOptions(base, fastFlow = true)
        assertTrue(fast.fast)
        assertEquals("low", fast.effort)
        assertEquals("low", fast.verbosity)
        assertTrue(fast.webSearch)
    }

    @Test
    fun fastFlowNotePrependsDirectiveWithoutDroppingMemoryNote() {
        assertNull(fastFlowNote(null, fastFlow = false))
        assertEquals("Memories:\n- A", fastFlowNote("Memories:\n- A", fastFlow = false))

        val onlyFast = fastFlowNote(null, fastFlow = true)!!
        assertTrue(onlyFast.startsWith("[Fast Flow]"))

        val withMemories = fastFlowNote("Memories:\n- A", fastFlow = true)!!
        assertTrue(withMemories.startsWith("[Fast Flow]"))
        assertTrue(withMemories.endsWith("Memories:\n- A"))
    }

    @Test
    fun shouldRelistenAssistOnlyAfterSuccessfulVoiceFlowTurnNotStayingInApp() {
        assertTrue(
            shouldRelistenAssist(
                fastFlow = true, voiceInitiated = true, source = Source.ASSIST,
                outcome = RunOutcome.FINISHED, cancelled = false, stayInApp = false,
            ),
        )
        assertFalse(
            shouldRelistenAssist(
                fastFlow = false, voiceInitiated = true, source = Source.ASSIST,
                outcome = RunOutcome.FINISHED, cancelled = false, stayInApp = false,
            ),
        )
        assertFalse(
            shouldRelistenAssist(
                fastFlow = true, voiceInitiated = false, source = Source.ASSIST,
                outcome = RunOutcome.FINISHED, cancelled = false, stayInApp = false,
            ),
        )
        assertFalse(
            shouldRelistenAssist(
                fastFlow = true, voiceInitiated = true, source = Source.APP,
                outcome = RunOutcome.FINISHED, cancelled = false, stayInApp = false,
            ),
        )
        assertFalse(
            shouldRelistenAssist(
                fastFlow = true, voiceInitiated = true, source = Source.ASSIST,
                outcome = RunOutcome.FINISHED, cancelled = true, stayInApp = false,
            ),
        )
        assertFalse(
            shouldRelistenAssist(
                fastFlow = true, voiceInitiated = true, source = Source.ASSIST,
                outcome = RunOutcome.FAILED, cancelled = false, stayInApp = false,
            ),
        )
        assertFalse(
            shouldRelistenAssist(
                fastFlow = true, voiceInitiated = true, source = Source.ASSIST,
                outcome = RunOutcome.FINISHED, cancelled = false, stayInApp = true,
            ),
        )
    }

    @Test
    fun assistSheetListensOnOpenWhenFastFlowIsOnEvenUnderSuggestAction() {
        assertTrue(
            shouldListenOnOpen(
                action = AssistAction.SUGGEST,
                openedBySystem = true,
                micGranted = true,
                inSheetRecognizer = true,
                canStartTask = true,
                keyguardLocked = false,
                screenOn = true,
                touchExploration = false,
                fastFlow = true,
            ),
        )
    }
}
