package ca.kpu.visitwise.visits

import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import java.time.Instant
import java.time.LocalDate

/** Fixed point in time so test results never depend on when the tests run. */
val TEST_VISIT_NOW: Instant = Instant.parse("2026-11-04T12:00:00Z")

/** The day of [TEST_VISIT_NOW] in UTC, the zone the visit tests use. */
val TEST_VISIT_TODAY: LocalDate = LocalDate.of(2026, 11, 4)

/** A completed visit on [date]; tests only pass the fields they care about. */
fun completedVisit(date: LocalDate, reason: String = "Check-up"): Visit =
    Visit(status = VisitStatus.COMPLETED, date = date, reason = reason, createdAt = TEST_VISIT_NOW)

/** A planned visit on [date]. */
fun plannedVisit(date: LocalDate, reason: String = "Follow-up appointment"): Visit =
    Visit(status = VisitStatus.PLANNED, date = date, reason = reason, createdAt = TEST_VISIT_NOW)

/** A question for the visit with [visitId], or an unattached one when it is null. */
fun question(text: String, visitId: Long? = null, done: Boolean = false): VisitItem =
    VisitItem(visitId = visitId, type = VisitItemType.QUESTION, text = text, done = done, createdAt = TEST_VISIT_NOW)

/** A follow-up of the visit with [visitId]. */
fun followUp(text: String, visitId: Long, done: Boolean = false, dueDate: LocalDate? = null): VisitItem =
    VisitItem(
        visitId = visitId,
        type = VisitItemType.FOLLOW_UP,
        text = text,
        dueDate = dueDate,
        done = done,
        createdAt = TEST_VISIT_NOW,
    )
