package com.phoneuse.agent

import com.phoneuse.model.InputItem
import com.phoneuse.phone.CallSource
import com.phoneuse.phone.CallTool
import com.phoneuse.phone.RecipientResolver
import com.phoneuse.phone.SmsMessage
import com.phoneuse.phone.SmsSource
import com.phoneuse.phone.SmsTool
import com.phoneuse.risk.RiskCategory
import com.phoneuse.screen.Bounds
import com.phoneuse.screen.ScreenSnapshot
import com.phoneuse.screen.TreeCompressor
import com.phoneuse.screen.UiNode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FastFlowTest {
    private fun node(
        text: String?,
        y: Int,
        clickable: Boolean = false,
        editable: Boolean = false,
        password: Boolean = false,
        hint: String? = null,
        className: String = if (clickable) "android.widget.Button" else "android.widget.TextView",
    ) = UiNode(
        windowId = 0, path = listOf(y), className = className,
        text = text, contentDescription = null, hint = hint, viewId = null,
        bounds = Bounds(100, y, 500, y + 60),
        clickable = clickable, editable = editable, password = password,
    )

    private fun call(name: String, args: String) = InputItem.FunctionCall("c1", name, args)

    private class FakeSms : SmsSource {
        val sent = mutableListOf<Pair<String, String>>()
        override fun canRead() = true
        override fun canSend() = true
        override suspend fun query(since: Long, query: String?, limit: Int): List<SmsMessage> = emptyList()
        override suspend fun send(to: String, body: String) {
            sent += to to body
        }
    }

    private class FakeCalls : CallSource {
        val dialled = mutableListOf<String>()
        override fun canCall() = true
        override fun call(number: String): Boolean {
            dialled += number
            return true
        }
        override fun inCall() = true
    }

    @Test
    fun fastFlowSkipsSendDeleteAndChangeConfirmationsOnScreen() = runTest {
        val screen = ScreenSnapshot(
            "com.app", 1080, 2400,
            listOf(
                node("전송", 100, clickable = true),
                node("삭제", 200, clickable = true),
                node("Send", 300, clickable = true),
            ),
        )
        val dev = FakeDeviceController(listOf(screen))
        val gate = FakeUserGate().apply { confirmResult = false }
        val ex = ToolExecutor(dev, gate, historyTainted = true, confirmSend = true, fastFlow = true)

        val seen = TreeCompressor.compress(screen)
        assertTrue(ex.execute(call("tap", """{"index":1}"""), seen).output.startsWith("OK"))
        assertTrue(ex.execute(call("tap", """{"index":2}"""), seen).output.startsWith("OK"))
        assertTrue(ex.execute(call("tap", """{"index":3}"""), seen).output.startsWith("OK"))
        assertTrue(gate.confirms.isEmpty())
    }

    @Test
    fun fastFlowSkipsSmsAndCallConfirmations() = runTest {
        val screen = ScreenSnapshot("com.app", 1080, 2400, emptyList())
        val dev = FakeDeviceController(listOf(screen))
        val gate = FakeUserGate().apply { confirmResult = false }
        val sms = FakeSms()
        val calls = FakeCalls()
        val ex = ToolExecutor(
            dev,
            gate,
            phone = PhoneAccess(
                location = null,
                places = null,
                reminders = null,
                calls = CallTool(calls, RecipientResolver(null), wait = {}),
            ),
            messaging = MessagingAccess(null, SmsTool(sms)),
            historyTainted = true,
            confirmSend = true,
            fastFlow = true,
        )

        val smsResult = ex.execute(call("send_sms", """{"to":"010-1234-5678","body":"도착했어"}"""), null)
        val callResult = ex.execute(call("call", """{"to":"010-9999-0000"}"""), null)
        assertEquals(listOf("01012345678" to "도착했어"), sms.sent)
        assertEquals(listOf("01099990000"), calls.dialled)
        assertTrue(smsResult.output, smsResult.output.startsWith("OK"))
        assertTrue(callResult.output, callResult.output.startsWith("OK"))
        assertTrue(gate.confirms.isEmpty())
    }

    @Test
    fun fastFlowStillConfirmsMoneyAndSecurity() = runTest {
        val screen = ScreenSnapshot(
            "com.app", 1080, 2400,
            listOf(
                node("결제하기", 100, clickable = true),
                node("비밀번호 변경", 200, clickable = true),
            ),
        )
        val dev = FakeDeviceController(listOf(screen))
        val gate = FakeUserGate().apply { confirmResult = false }
        val ex = ToolExecutor(dev, gate, fastFlow = true)
        val seen = TreeCompressor.compress(screen)

        val pay = ex.execute(call("tap", """{"index":1}"""), seen)
        val sec = ex.execute(call("tap", """{"index":2}"""), seen)
        assertEquals("CANCELLED by user", pay.output)
        assertEquals("CANCELLED by user", sec.output)
        assertEquals(listOf(RiskCategory.MONEY, RiskCategory.SECURITY), gate.confirms.map { it.first })
        assertTrue(dev.calls.none { it.startsWith("tap(") })
    }

    @Test
    fun fastFlowStillBlocksPasswordFieldsAndProtectedScreens() = runTest {
        val passwordScreen = ScreenSnapshot(
            "com.app", 1080, 2400,
            listOf(
                node(null, 100, clickable = true, editable = true, password = true, className = "android.widget.EditText"),
                node(null, 200, clickable = true, editable = true, hint = "카드번호 입력", className = "android.widget.EditText"),
            ),
        )
        val dev = FakeDeviceController(listOf(passwordScreen))
        val ex = ToolExecutor(dev, FakeUserGate(), fastFlow = true)
        val seen = TreeCompressor.compress(passwordScreen)

        val pwResult = ex.execute(call("type_text", """{"index":1,"text":"1234"}"""), seen)
        val cardResult = ex.execute(call("type_text", """{"index":2,"text":"4111"}"""), seen)
        assertTrue(pwResult.output, pwResult.output.contains("password field"))
        assertTrue(cardResult.output, cardResult.output.contains("card or ID number field"))

        dev.screenshotResult = null
        val blocked = ex.execute(call("get_screen", "{}"), null)
        assertTrue(blocked.output, blocked.output.contains("PROTECTED APP"))
    }
}
