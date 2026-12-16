package dev.heyshaquib.melodrift.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionAuthorizationTest {

    @Test
    fun `own app and system media controllers are allowed`() {
        assertTrue(isControllerAllowed("dev.heyshaquib.melodrift", "dev.heyshaquib.melodrift", false, false, false))
        assertTrue(isControllerAllowed("com.android.systemui", "dev.heyshaquib.melodrift", false, false, false))
        assertTrue(isControllerAllowed("com.google.android.projection.gearhead", "dev.heyshaquib.melodrift", false, false, false))
    }

    @Test
    fun `automotive and trusted controllers keep working`() {
        assertTrue(isControllerAllowed("vendor.car", "dev.heyshaquib.melodrift", false, true, false))
        assertTrue(isControllerAllowed("vendor.companion", "dev.heyshaquib.melodrift", false, false, true))
        assertTrue(isControllerAllowed("vendor.trusted", "dev.heyshaquib.melodrift", true, false, false))
    }

    @Test
    fun `an app granted media control by the user is allowed`() {
        // Dynamic Island / game-booster apps with notification access, which
        // Media3 reports as untrusted under package visibility.
        assertTrue(isControllerAllowed("app.island", "dev.heyshaquib.melodrift", false, false, false, mediaControlGranted = true))
    }

    @Test
    fun `an unknown third-party app is rejected`() {
        assertFalse(isControllerAllowed("com.example.malware", "dev.heyshaquib.melodrift", false, false, false))
    }
}
