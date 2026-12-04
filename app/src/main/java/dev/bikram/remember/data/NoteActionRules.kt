package dev.bikram.remember.data

/*
 * What a notification action needs and what a valid target looks like. The phone's action picker and the browser's
 * editor (through the web companion API) share these, so a target typed in one is judged the same in the other.
 */

/** Whether the action points at something the user has to supply (a number, an address, a link, an app...). */
internal fun ActionType.requiresDetails(): Boolean =
    when (this) {
        ActionType.CALL_NUMBER,
        ActionType.SEND_MESSAGE,
        ActionType.SEND_EMAIL,
        ActionType.GET_DIRECTIONS,
        ActionType.OPEN_LINK,
        ActionType.OPEN_APP,
        ActionType.OPEN_SHORTCUT,
        -> true
        ActionType.COPY_TO_CLIPBOARD,
        ActionType.SHARE_CONTENT,
        ActionType.MARK_AS_DONE,
        ActionType.SNOOZE,
        -> false
    }

/** Digits with the usual separators, an optional leading `+`, and an optional extension ("x12" / "ext. 12"). */
internal fun String.isValidPhoneActionValue(): Boolean =
    trim().let { value ->
        value.any { it.isDigit() } &&
            value.matches(
                Regex(
                    pattern = """^\+?[0-9\s().-]+(?:\s*(?:x|ext\.?)\s*[0-9]+)?$""",
                    option = RegexOption.IGNORE_CASE,
                ),
            )
    }

/** The shape of `android.util.Patterns.EMAIL_ADDRESS`, as plain Kotlin so it can also run in JVM unit tests. */
private val EMAIL_ADDRESS_PATTERN = Regex("""[a-zA-Z0-9+._%\-]{1,256}@[a-zA-Z0-9][a-zA-Z0-9\-]{0,64}(\.[a-zA-Z0-9][a-zA-Z0-9\-]{0,25})+""")

internal fun String.isValidEmailActionValue(): Boolean = EMAIL_ADDRESS_PATTERN.matches(trim())
