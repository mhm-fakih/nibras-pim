package com.nibras.pim.service;

import com.nibras.pim.domain.Task;
import com.nibras.pim.domain.lookup.WorkStatus;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import java.time.LocalDateTime;

/**
 * The one definition of an overdue task, used everywhere a task is called overdue — the Overdue
 * report and list filter, the dashboard count, the desktop notification, the work board and (through
 * the sync export's {@code activeStatus}) the phone's notification:
 *
 * <ul>
 *   <li>its due date ({@code endDate}) has passed,</li>
 *   <li>its status is active — no status, or one marked active (Needs Action, In progress,
 *       Pending…); a finished, deferred or cancelled task is not overdue, and</li>
 *   <li>it is bookmarked — the rest of the backlog's past dates are not reminders.</li>
 * </ul>
 */
public final class TaskOverdue {

    private TaskOverdue() {
    }

    /** Active: no status (unset is not finished), or a status marked active. */
    public static boolean activeStatus(WorkStatus s) {
        return s == null || Boolean.TRUE.equals(s.getMarkedAsActive());
    }

    public static boolean is(Task t, LocalDateTime now) {
        return t.getEndDate() != null && t.getEndDate().isBefore(now)
                && Boolean.TRUE.equals(t.getBookmarked())
                && activeStatus(t.getStatus());
    }

    /** The same, as a query predicate over tasks. */
    public static Predicate predicate(Root<?> root, CriteriaBuilder cb, LocalDateTime now) {
        var status = root.join("status", JoinType.LEFT);
        return cb.and(
                cb.lessThan(root.<LocalDateTime>get("endDate"), now),
                cb.isTrue(root.<Boolean>get("bookmarked")),
                cb.or(cb.isNull(root.get("status")), cb.isTrue(status.<Boolean>get("markedAsActive"))));
    }
}
