package dev.heyshaquib.melodrift.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileCardStyleTest {

    @Test
    fun encodeAndDecode_roundTripsAllFields() {
        val custom = ProfileCardStyle(
            background = ProfileCardBackground.ARTWORK,
            shape = ProfileCardShape.SQUARE,
            parts = setOf(ProfileCardPart.IDENTITY, ProfileCardPart.SOUND, ProfileCardPart.TRAITS),
        )
        assertEquals(custom, ProfileCardStyle.decode(custom.encode()))
    }

    @Test
    fun decode_handlesNullBlankEmptyPartsAndInvalidTokens() {
        assertEquals(ProfileCardStyle(), ProfileCardStyle.decode(null))
        assertEquals(ProfileCardStyle(), ProfileCardStyle.decode("   "))

        val noneSelected = ProfileCardStyle.decode("DARK,STORY,")
        assertEquals(ProfileCardBackground.DARK, noneSelected.background)
        assertEquals(ProfileCardShape.STORY, noneSelected.shape)
        assertTrue(noneSelected.parts.isEmpty())

        val partialFallback = ProfileCardStyle.decode("UNKNOWN_BG,SQUARE,IDENTITY|NOT_A_PART")
        assertEquals(ProfileCardBackground.COLOR, partialFallback.background)
        assertEquals(ProfileCardShape.SQUARE, partialFallback.shape)
        assertEquals(setOf(ProfileCardPart.IDENTITY), partialFallback.parts)
    }

    @Test
    fun toggled_addsAndRemovesPart() {
        val start = ProfileCardStyle(parts = setOf(ProfileCardPart.IDENTITY))
        val added = start.toggled(ProfileCardPart.SOUND)
        assertEquals(setOf(ProfileCardPart.IDENTITY, ProfileCardPart.SOUND), added.parts)
        assertEquals(setOf(ProfileCardPart.IDENTITY), added.toggled(ProfileCardPart.SOUND).parts)
    }
}
