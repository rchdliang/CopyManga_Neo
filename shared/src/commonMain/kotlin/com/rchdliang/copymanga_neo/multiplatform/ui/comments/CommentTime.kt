package com.rchdliang.copymanga_neo.multiplatform.ui.comments

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** An instant and display zone, so both runtime and fixed previews use the same date policy. */
internal data class CommentMoment(val instant: Instant, val zone: TimeZone) {
    companion object {
        fun now(): CommentMoment = CommentMoment(Clock.System.now(), TimeZone.currentSystemDefault())
    }
}

@Composable
internal fun rememberCommentMoment() = produceState(CommentMoment.now()) {
    while (true) {
        value = CommentMoment.now()
        delay(60_000)
    }
}

/** Original policy: relative under an hour, time today, yesterday, month-day, then full date. */
internal object CommentTime {
    fun format(raw: String, now: CommentMoment = CommentMoment.now()): String {
        val instant = parse(raw, now.zone) ?: return "时间未知"
        return format(instant, now)
    }

    fun formatUpdate(raw: String, now: CommentMoment = CommentMoment.now()): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length == 10) {
            val date = runCatching { LocalDate.parse(trimmed) }.getOrNull()
            if (date != null) {
                val today = now.instant.toLocalDateTime(now.zone).date
                return when {
                    date == today -> "今天"
                    date == today.minus(DatePeriod(days = 1)) -> "昨天"
                    date.year == today.year -> "${date.month.ordinal.plus(1).twoDigits()}-${date.day.twoDigits()}"
                    else -> date.toString()
                }
            }
        }
        val instant = parse(trimmed, now.zone) ?: return trimmed
        return format(instant, now)
    }

    fun format(instant: Instant, now: CommentMoment): String {
        val created = instant.toLocalDateTime(now.zone)
        val date = created.date
        val today = now.instant.toLocalDateTime(now.zone).date
        val elapsed = now.instant - instant
        val time = "${created.hour.twoDigits()}:${created.minute.twoDigits()}"
        return when {
            // 页面时钟每分钟刷新一次，新收到的时间可能略晚于当前快照。
            elapsed.absoluteValue < 1.minutes -> "刚刚"
            elapsed >= 1.minutes && elapsed < 1.hours -> "${elapsed.inWholeMinutes}分钟前"
            date == today -> time
            date == today.minus(DatePeriod(days = 1)) -> "昨天 $time"
            date.year == today.year -> "${date.month.ordinal.plus(1).twoDigits()}-${date.day.twoDigits()}"
            else -> date.toString()
        }
    }

    private fun Int.twoDigits() = toString().padStart(2, '0')

    private fun parse(raw: String, zone: TimeZone): Instant? {
        val value = raw.trim().replace(' ', 'T')
        runCatching { Instant.parse(value) }.getOrNull()?.let { return it }
        runCatching { LocalDateTime.parse(value).toInstant(zone) }.getOrNull()?.let { return it }
        runCatching { LocalDate.parse(value).atStartOfDayIn(zone) }.getOrNull()?.let { return it }
        val timestamp = value.toLongOrNull() ?: return null
        return runCatching {
            if (value.length <= 10) Instant.fromEpochSeconds(timestamp)
            else Instant.fromEpochMilliseconds(timestamp)
        }.getOrNull()
    }
}
