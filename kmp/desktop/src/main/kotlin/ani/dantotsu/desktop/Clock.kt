package ani.dantotsu.desktop

import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Whether the person's system counts the hours to 24. Null where it isn't known: then the language decides. */
var hoursTo24: Boolean? = null

/** For times of the day, as the system writes them. */
val clockTime: DateTimeFormatter
    get() = when (hoursTo24) {
        true -> DateTimeFormatter.ofPattern("HH:mm")
        false -> DateTimeFormatter.ofPattern("h:mm a")
        null -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    }
