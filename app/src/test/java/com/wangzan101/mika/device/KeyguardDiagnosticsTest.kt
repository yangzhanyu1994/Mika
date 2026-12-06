package com.wangzan101.mika.device

import com.wangzan101.mika.core.device.CredentialKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyguardDiagnosticsTest {
    @Test fun fieldKeepsOnlyBoundedTechnicalProperties() {
        val diagnostic = KeyguardDiagnostics.field(
            id = "com.android.systemui:id/pinEntry secret text\nnext",
            className = "com.android.keyguard.PasswordTextView",
            editable = false,
            numeric = false,
            untyped = false,
            digitPad = true,
            focused = true,
            match = CredentialKind.Pin,
        )
        assertTrue("com.android.systemui:id/pinEntry" in diagnostic)
        assertTrue("class=com.android.keyguard.PasswordTextView" in diagnostic)
        assertTrue("match=pin" in diagnostic)
        assertFalse("secret text" in diagnostic)
        assertFalse('\n' in diagnostic)
    }

    @Test fun namesAreAsciiAndLengthLimited() {
        val name = KeyguardDiagnostics.name("x".repeat(200) + "秘密")
        assertEquals(160, name.length)
        assertTrue(name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_.\$:/-" })
        assertEquals("unknown", KeyguardDiagnostics.name(null))
    }

    @Test fun windowExplainsWhyNoFieldOrPinPadMatched() {
        assertEquals(
            "window[index=2,focused=false,password_nodes=0,digits=10,pad_keys=9,pin_layout=false]",
            KeyguardDiagnostics.window(2, false, 0, 10, 9, false),
        )
    }

    @Test fun windowInventoryContainsOnlyTechnicalProperties() {
        assertEquals(
            "window_info[index=0,type=2032,package=com.android.systemui,focused=true,active=true]",
            KeyguardDiagnostics.windowInfo(0, 2032, "com.android.systemui", focused = true, active = true),
        )
        val redacted = KeyguardDiagnostics.windowInfo(1, 1, "user text\nnext", focused = false, active = false)
        assertFalse("user text" in redacted)
        assertFalse('\n' in redacted)
    }

    @Test fun failureExplanationsCoverUnsupportedAndOtherStates() {
        val noSysUi = KeyguardDiagnostics.explainFailure(
            "unsupported_keyguard",
            diagnostics = listOf("display_windows=1", "systemui_windows=0"),
        )!!
        assertTrue("SystemUI" in noSysUi)
        assertTrue("systemui_windows=0" in noSysUi)

        val noPad = KeyguardDiagnostics.explainFailure(
            "unsupported_keyguard",
            diagnostics = listOf("window[index=0,focused=true,password_nodes=0,digits=0,pad_keys=0,pin_layout=false]"),
        )!!
        assertTrue("息屏/生物识别引导页" in noPad)

        val mismatch = KeyguardDiagnostics.explainFailure(
            "credential_kind_mismatch",
            storedKind = CredentialKind.Password,
            detectedKind = CredentialKind.Pin,
        )!!
        assertTrue("密码" in mismatch && "数字 PIN" in mismatch)

        val sourceDiag = KeyguardDiagnostics.source("active_root", listOf(0, 2), 1, "com.android.systemui秘密")
        assertTrue("source=active_root" in sourceDiag && "display_ids=0/2" in sourceDiag)
        assertFalse("秘密" in sourceDiag)

        val probeDiag = KeyguardDiagnostics.probe(1, CredentialKind.Pin, true)
        assertEquals("credential_probe[matches=1,detected=pin,ready=true]", probeDiag)

        val withNavigationPrefix = KeyguardDiagnostics.explainFailure(
            "unsupported_keyguard",
            diagnostics = listOf(
                "reveal_credential_from_lockscreen[sent=false,elapsed_ms=750,attempts=1]",
                "dismiss[sent=true,elapsed_ms=20,attempts=1]",
                "reveal_credential[sent=true,elapsed_ms=30,attempts=1]",
                "reveal_credential_fallback[sent=false,elapsed_ms=5,attempts=1]",
                "display_windows=1",
                "systemui_windows=1",
                "window[index=0,focused=true,password_nodes=0,digits=0,pad_keys=0,pin_layout=false]",
            ),
        )!!
        assertTrue("息屏/生物识别引导页" in withNavigationPrefix)
        assertTrue("window[index=0" in withNavigationPrefix)
    }
}
