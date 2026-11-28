package dev.fish.fugu.tools.reminders

import dev.fish.fugu.data.db.ReminderEntity
import dev.fish.fugu.data.reminders.ReminderRepository
import dev.fish.fugu.data.settings.ToolSettings
import dev.fish.fugu.llm.ToolSpec
import dev.fish.fugu.tools.ContextualTool
import dev.fish.fugu.tools.Tool
import dev.fish.fugu.tools.ToolArgumentException
import dev.fish.fugu.tools.ToolContext
import dev.fish.fugu.tools.ToolOutcome
import dev.fish.fugu.tools.integerProperty
import dev.fish.fugu.tools.objectSchema
import dev.fish.fugu.tools.optionalInt
import dev.fish.fugu.tools.optionalString
import dev.fish.fugu.tools.requireString
import dev.fish.fugu.tools.stringProperty
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

class ReminderClock(val zone: () -> ZoneId = ZoneId::systemDefault, val now: () -> Long = System::currentTimeMillis) {
    fun format(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).atZone(zone()).format(FORMAT)

    fun parseLocal(raw: String): Long = try {
        LocalDateTime.parse(raw.trim().replace(' ', 'T')).atZone(zone()).toInstant().toEpochMilli()
    } catch (e: DateTimeParseException) {
        throw ToolArgumentException("at must look like 2026-10-08T18:30 in the user's local time")
    }

    private companion object {
        val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE yyyy-MM-dd HH:mm", Locale.ENGLISH)
    }
}

private fun ReminderEntity.describe(clock: ReminderClock) = "[$id] ${clock.format(triggerAt)}: $text"

class SetReminderTool(private val reminders: ReminderRepository, private val clock: ReminderClock = ReminderClock()) : ContextualTool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Schedules a reminder: at the given moment the user gets a notification with your text, and tapping it " +
            "opens this chat. Give either an exact local time in \"at\" or a delay in \"in_minutes\", not both. Write the text " +
            "as the note the user should read, in their language.",
        parameters = objectSchema(required = listOf("text")) {
            stringProperty("text", "What to remind about, up to ${ReminderRepository.MAX_TEXT} characters")
            stringProperty("at", "Local date and time, ISO format like 2026-10-08T18:30")
            integerProperty("in_minutes", "Minutes from now", minimum = 1, maximum = MAX_MINUTES)
        },
    )

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings, context: ToolContext): ToolOutcome {
        val at = arguments.optionalString("at")
        val minutes = arguments.optionalInt("in_minutes")
        val triggerAt = when {
            at != null && minutes != null -> throw ToolArgumentException("Give either at or in_minutes, not both")
            at != null -> clock.parseLocal(at)
            minutes != null -> clock.now() + minutes.coerceIn(1, MAX_MINUTES) * MILLIS_PER_MINUTE
            else -> throw ToolArgumentException("Either at or in_minutes is required")
        }
        val reminder = try {
            reminders.create(arguments.requireString("text"), triggerAt, context.chatId)
        } catch (e: IllegalArgumentException) {
            return ToolOutcome.error(e.message.orEmpty())
        }
        val notes = buildList {
            if (!reminders.canNotify) add("Notifications are turned off for the app, so the user will not see it until they allow them.")
            if (!reminders.canScheduleExact) add("Exact alarms are not allowed, so it may arrive a few minutes late.")
        }
        return ToolOutcome((listOf("Reminder set ${reminder.describe(clock)}") + notes).joinToString("\n"))
    }

    companion object {
        const val NAME = "set_reminder"
        private const val MAX_MINUTES = 525_600
        private const val MILLIS_PER_MINUTE = 60_000L
    }
}

class ListRemindersTool(private val reminders: ReminderRepository, private val clock: ReminderClock = ReminderClock()) : Tool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Lists reminders that have not fired yet, with their ids, soonest first.",
        parameters = objectSchema(required = emptyList()) {},
    )

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings): ToolOutcome {
        val upcoming = reminders.upcoming()
        if (upcoming.isEmpty()) return ToolOutcome("No upcoming reminders")
        return ToolOutcome(upcoming.joinToString("\n") { it.describe(clock) })
    }

    companion object {
        const val NAME = "list_reminders"
    }
}

class CancelReminderTool(private val reminders: ReminderRepository) : Tool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Cancels a reminder by its id from ${ListRemindersTool.NAME}.",
        parameters = objectSchema(required = listOf("id")) {
            stringProperty("id", "Reminder id")
        },
    )

    override suspend fun execute(arguments: JsonObject, settings: ToolSettings): ToolOutcome {
        val id = arguments.requireString("id")
        return if (reminders.cancel(id)) ToolOutcome("Reminder $id cancelled") else ToolOutcome.error("No upcoming reminder with id $id")
    }

    companion object {
        const val NAME = "cancel_reminder"
    }
}
