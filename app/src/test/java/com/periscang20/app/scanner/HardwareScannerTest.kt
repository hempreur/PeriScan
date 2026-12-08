package com.periscang20.app.scanner

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.os.Bundle
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Scanner intégré Honeywell (Intent API) et lecteurs en mode clavier. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HardwareScannerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun installHoneywellService() {
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = HardwareScanner.SERVICE_PACKAGE })
    }

    @Test
    fun claim_sendsHoneywellIntent_withDataIntentAction() {
        installHoneywellService()
        val scanner = HardwareScanner(context)
        assertTrue(scanner.isHoneywellAvailable)
        scanner.claim()
        val sent = shadowOf(context as android.app.Application).broadcastIntents.last { it.action == HardwareScanner.ACTION_CLAIM_SCANNER }
        assertEquals(HardwareScanner.SERVICE_PACKAGE, sent.`package`)
        assertEquals("dcs.scanner.imager", sent.getStringExtra(HardwareScanner.EXTRA_SCANNER))
        val props = sent.getBundleExtra(HardwareScanner.EXTRA_PROPERTIES)!!
        assertTrue(props.getBoolean("DPR_DATA_INTENT"))
        assertEquals(HardwareScanner.ACTION_BARCODE_DATA, props.getString("DPR_DATA_INTENT_ACTION"))
        scanner.release()
        assertTrue(shadowOf(context as android.app.Application).broadcastIntents.any { it.action == HardwareScanner.ACTION_RELEASE_SCANNER })
    }

    @Test
    fun barcodeBroadcast_isPublished() = runBlocking<Unit> {
        installHoneywellService()
        val scanner = HardwareScanner(context)
        scanner.claim()
        val received = async { withTimeout(5_000) { scanner.scans.first() } }
        yield()
        context.sendBroadcast(
            Intent(HardwareScanner.ACTION_BARCODE_DATA).putExtra("data", "3270190207924\r\n").putExtra("codeId", "d").putExtra("version", 1),
        )
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val scan = received.await()
        assertEquals("3270190207924", scan.code)
        assertEquals(ScanInput.Source.HONEYWELL, scan.source)
        scanner.release()
    }

    @Test
    fun noHoneywellService_claimDoesNothing() {
        val scanner = HardwareScanner(context)
        assertFalse(scanner.isHoneywellAvailable)
        scanner.claim()
        assertTrue(shadowOf(context as android.app.Application).broadcastIntents.none { it.action == HardwareScanner.ACTION_CLAIM_SCANNER })
    }

    @Test
    fun keyboardWedge_fastKeysThenEnter_isACode() {
        val codes = mutableListOf<String>()
        val w = KeyboardWedgeCapture { codes += it }
        var t = 1_000L
        "3270190207924".forEach { ch -> assertTrue(w.process(true, KeyEvent.KEYCODE_0 + (ch - '0'), ch.code, t)); t += 10 }
        assertTrue(w.process(true, KeyEvent.KEYCODE_ENTER, 0, t))
        assertEquals(listOf("3270190207924"), codes)
    }

    @Test
    fun keyboardWedge_slowTypingOrShortInput_isNotACode() {
        val codes = mutableListOf<String>()
        val w = KeyboardWedgeCapture { codes += it }
        var t = 0L
        "1234".forEach { ch -> w.process(true, KeyEvent.KEYCODE_0, ch.code, t); t += 500 }
        assertFalse(w.process(true, KeyEvent.KEYCODE_ENTER, 0, t))
        "12".forEach { ch -> w.process(true, KeyEvent.KEYCODE_0, ch.code, t); t += 5 }
        w.process(true, KeyEvent.KEYCODE_ENTER, 0, t)
        assertTrue(codes.isEmpty())
    }

    @Suppress("unused")
    private val unusedBundle = Bundle()
}
