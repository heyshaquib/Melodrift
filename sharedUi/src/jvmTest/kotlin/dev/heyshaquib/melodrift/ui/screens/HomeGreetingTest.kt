package dev.heyshaquib.melodrift.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGreetingTest {

    @Test
    fun homeGreetingDaypart_matchesAllBoundaryHours() {
        assertEquals(HomeGreetingDaypart.NIGHT, homeGreetingDaypart(0))
        assertEquals(HomeGreetingDaypart.NIGHT, homeGreetingDaypart(4))
        assertEquals(HomeGreetingDaypart.MORNING, homeGreetingDaypart(5))
        assertEquals(HomeGreetingDaypart.MORNING, homeGreetingDaypart(11))
        assertEquals(HomeGreetingDaypart.AFTERNOON, homeGreetingDaypart(12))
        assertEquals(HomeGreetingDaypart.AFTERNOON, homeGreetingDaypart(16))
        assertEquals(HomeGreetingDaypart.EVENING, homeGreetingDaypart(17))
        assertEquals(HomeGreetingDaypart.EVENING, homeGreetingDaypart(20))
        assertEquals(HomeGreetingDaypart.NIGHT, homeGreetingDaypart(21))
        assertEquals(HomeGreetingDaypart.NIGHT, homeGreetingDaypart(23))
    }

    @Test
    fun homeGreetingOptionIndex_alwaysInRange() {
        assertEquals(0, homeGreetingOptionIndex(0))
        assertEquals(1, homeGreetingOptionIndex(1))
        assertEquals(2, homeGreetingOptionIndex(2))
        assertEquals(0, homeGreetingOptionIndex(3))
        assertEquals(2, homeGreetingOptionIndex(-1))
        assertEquals(1, homeGreetingOptionIndex(-2))
    }

    @Test
    fun firstGreetingWord_extractsLeadingToken() {
        assertEquals("", firstGreetingWord(""))
        assertEquals("", firstGreetingWord("   \t "))
        assertEquals("Shaquib", firstGreetingWord("Shaquib"))
        assertEquals("Shaquib", firstGreetingWord("  Shaquib   Khan "))
    }
}
