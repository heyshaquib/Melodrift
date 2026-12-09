package dev.heyshaquib.melodrift

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.heyshaquib.melodrift.playback.LocalOnlyDataSourceFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/**
 * Runtime on-device verification of Melodrift's offline guarantee:
 * no network permissions in the installed package, cleartext traffic disabled,
 * and remote schemes blocked before any socket is created.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class OfflineGuaranteeInstrumentedTest {

    @Test
    fun packageHoldsNoNetworkPermissions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }

        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        val forbidden = listOf(
            Manifest.permission.INTERNET,
            Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.CHANGE_NETWORK_STATE,
            Manifest.permission.CHANGE_WIFI_STATE,
            "android.permission.NEARBY_WIFI_DEVICES",
        )
        for (perm in forbidden) {
            assertFalse("Package must not request $perm", perm in requested)
            assertEquals(
                "Package must not hold $perm",
                PackageManager.PERMISSION_DENIED,
                context.checkSelfPermission(perm),
            )
        }
    }

    @Test
    fun cleartextTrafficIsDisabled() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cleartextAllowed = (context.applicationInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0
        assertFalse("FLAG_USES_CLEARTEXT_TRAFFIC must be disabled", cleartextAllowed)
    }

    @Test
    fun localOnlyDataSourceRejectsNetworkUris() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val factory = LocalOnlyDataSourceFactory(context)
        for (url in listOf("https://example.com/audio.mp3", "http://127.0.0.1:8080/test.flac")) {
            val source = factory.createDataSource()
            try {
                source.open(DataSpec(Uri.parse(url)))
                fail("Expected LocalOnlyDataSourceFactory to reject $url")
            } catch (expected: IOException) {
                assertTrue(
                    "Unexpected rejection message for $url: ${expected.message}",
                    expected.message?.contains("Offline-only build blocked") == true,
                )
            } finally {
                runCatching { source.close() }
            }
        }
    }
}
