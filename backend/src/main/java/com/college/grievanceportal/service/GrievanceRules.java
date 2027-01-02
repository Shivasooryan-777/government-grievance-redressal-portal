package com.college.grievanceportal.service;

import com.college.grievanceportal.model.entity.Grievance;
import com.college.grievanceportal.model.enums.Status;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;

/**
 * The time limits and ordering rules for complaints, kept in one place.
 */
public final class GrievanceRules {

    /** A complaint should be closed within this time of being filed or reopened. */
    public static final Duration RESOLUTION_TARGET = Duration.ofDays(15);

    /** A citizen can reopen a complaint for this long after each resolution. */
    public static final Duration REOPEN_WINDOW = Duration.ofDays(15);

    public static final int MAX_REOPENS = 2;

    /** An identical complaint sent again within this time is treated as an accidental double submit. */
    public static final Duration DUPLICATE_WINDOW = Duration.ofMinutes(2);

    private GrievanceRules() {
    }

    /**
     * @return the last moment this complaint can be reopened, or null if it cannot be reopened at all
     */
    public static Instant reopenUntil(Grievance grievance) {
        if (grievance.getStatus() != Status.RESOLVED
                || grievance.getResolvedAt() == null
                || grievance.getReopenCount() >= MAX_REOPENS) {
            return null;
        }
        return grievance.getResolvedAt().plus(REOPEN_WINDOW);
    }

    public static boolean canReopen(Grievance grievance, Instant now) {
        Instant until = reopenUntil(grievance);
        return until != null && !now.isAfter(until);
    }

    public static boolean isOverdue(Grievance grievance, Instant now) {
        return grievance.getStatus().isOpen() && grievance.getDueAt() != null && now.isAfter(grievance.getDueAt());
    }

    /**
     * Officer queue order: overdue first, then highest priority, then the longest-waiting.
     */
    public static Comparator<Grievance> queueOrder(Instant now) {
        return Comparator.comparing((Grievance grievance) -> !isOverdue(grievance, now))
                .thenComparing(Grievance::getPriority, Comparator.reverseOrder())
                .thenComparing(Grievance::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Grievance::getId, Comparator.nullsLast(Comparator.naturalOrder()));
    }
}
