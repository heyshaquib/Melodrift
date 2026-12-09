package dev.heyshaquib.melodrift.ui.screens

import androidx.compose.runtime.Composable
import dev.heyshaquib.melodrift.sharedui.resources.Res
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_afternoon_1
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_afternoon_2
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_afternoon_3
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_evening_1
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_evening_2
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_evening_3
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_morning_1
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_morning_2
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_morning_3
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_named
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_night_1
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_night_2
import dev.heyshaquib.melodrift.sharedui.resources.home_greeting_night_3
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.time.LocalTime
import kotlin.random.Random

enum class HomeGreetingDaypart {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT,
}

private val sessionGreetingVariant: Int = Random.nextInt(1 shl 16)
private val WHITESPACE = Regex("\\s+")

internal fun homeGreetingDaypart(hour: Int): HomeGreetingDaypart = when (hour) {
    in 5..11 -> HomeGreetingDaypart.MORNING
    in 12..16 -> HomeGreetingDaypart.AFTERNOON
    in 17..20 -> HomeGreetingDaypart.EVENING
    else -> HomeGreetingDaypart.NIGHT
}

internal fun homeGreetingOptionIndex(variant: Int = sessionGreetingVariant): Int =
    ((variant % 3) + 3) % 3

internal fun firstGreetingWord(name: String): String =
    name.trim().split(WHITESPACE).firstOrNull().orEmpty()

private fun greetingResourceFor(daypart: HomeGreetingDaypart, option: Int): StringResource =
    when (daypart) {
        HomeGreetingDaypart.MORNING -> when (option) {
            0 -> Res.string.home_greeting_morning_1
            1 -> Res.string.home_greeting_morning_2
            else -> Res.string.home_greeting_morning_3
        }
        HomeGreetingDaypart.AFTERNOON -> when (option) {
            0 -> Res.string.home_greeting_afternoon_1
            1 -> Res.string.home_greeting_afternoon_2
            else -> Res.string.home_greeting_afternoon_3
        }
        HomeGreetingDaypart.EVENING -> when (option) {
            0 -> Res.string.home_greeting_evening_1
            1 -> Res.string.home_greeting_evening_2
            else -> Res.string.home_greeting_evening_3
        }
        HomeGreetingDaypart.NIGHT -> when (option) {
            0 -> Res.string.home_greeting_night_1
            1 -> Res.string.home_greeting_night_2
            else -> Res.string.home_greeting_night_3
        }
    }

/**
 * Process-stable personalized time-of-day Home greeting adapted from Mornye (`home_greeting.dart`).
 */
@Composable
fun rememberHomeGreeting(
    name: String = "",
    hour: Int = LocalTime.now().hour,
): String {
    val phrase = stringResource(
        greetingResourceFor(
            daypart = homeGreetingDaypart(hour),
            option = homeGreetingOptionIndex(),
        ),
    )
    val first = firstGreetingWord(name)
    return if (first.isEmpty()) {
        phrase
    } else {
        stringResource(Res.string.home_greeting_named, phrase, first)
    }
}
