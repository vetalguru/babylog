package org.vetalguru.babylog.record

import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Rules

/** A timer that has run for more than a day: it can't end now, the person picks when it ended. */
class TooLongException(val event: Event) : IllegalStateException("${event.type} ${event.id} has run for more than a day")

/** True when [e] still runs and started more than a day before [nowMs]: Stop has to ask when it ended. */
fun tooLong(e: Event, nowMs: Long): Boolean = e.endedAt == null && !e.deleted && nowMs - e.startedAt > Rules.DAY

/** The latest end a running [e] can take at [nowMs]: now, or a day after its start when that is earlier. */
fun latestEnd(e: Event, nowMs: Long): Long = minOf(nowMs, e.startedAt + Rules.DAY)
