package dev.heyshaquib.melodrift.ui.theme

import androidx.compose.ui.graphics.Color
import dev.heyshaquib.melodrift.data.settings.AccentColor
import dev.heyshaquib.melodrift.data.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class AccentThemeTest {

    @Test
    fun defaultAccentColor_isRed() {
        assertEquals(AccentColor.RED, AppSettings.accentColor.value)
    }

    @Test
    fun melodriftColorScheme_redUsesSystemRedWithMornyeContrast() {
        val dark = melodriftColorScheme(darkTheme = true, accent = AccentColor.RED)
        assertEquals(SystemRedDark, dark.primary)
        assertEquals(Color.White, dark.onPrimary)

        val light = melodriftColorScheme(darkTheme = false, accent = AccentColor.RED)
        assertEquals(SystemRedLight, light.primary)
        assertEquals(Color.White, light.onPrimary)
    }

    @Test
    fun melodriftColorScheme_monochromeRestoresOriginalPrimaryColors() {
        val dark = melodriftColorScheme(darkTheme = true, accent = AccentColor.MONOCHROME)
        assertEquals(Color.White, dark.primary)
        assertEquals(Color.Black, dark.onPrimary)

        val light = melodriftColorScheme(darkTheme = false, accent = AccentColor.MONOCHROME)
        assertEquals(Color.Black, light.primary)
        assertEquals(Color.White, light.onPrimary)
    }
}
