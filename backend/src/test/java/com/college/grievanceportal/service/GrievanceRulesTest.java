package com.college.grievanceportal.service;

import com.college.grievanceportal.model.entity.Grievance;
import com.college.grievanceportal.model.enums.Priority;
import com.college.grievanceportal.model.enums.Status;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrievanceRulesTest {

    private static final Instant NOW = Instant.parse("2027-01-20T10:00:00Z");

    @ParameterizedTest(name = "{0} to {1}: {2}")
    @DisplayName("Officers can only move a complaint forward")
    @CsvSource({
            "PENDING, PENDING, false", "PENDING, IN_PROGRESS, true", "PENDING, RESOLVED, true", "PENDING, REJECTED, true",
            "IN_PROGRESS, PENDING, false", "IN_PROGRESS, IN_PROGRESS, false", "IN_PROGRESS, RESOLVED, true", "IN_PROGRESS, REJECTED, true",
            "RESOLVED, PENDING, false", "RESOLVED, IN_PROGRESS, false", "RESOLVED, RESOLVED, false", "RESOLVED, REJECTED, false",
            "REJECTED, PENDING, false", "REJECTED, IN_PROGRESS, false", "REJECTED, RESOLVED, false", "REJECTED, REJECTED, false"
    })
    void officerStatusChanges(Status from, Status to, boolean allowed) {
        assertEquals(allowed, from.canOfficerChangeTo(to));
    }

    @Test
    @DisplayName("Reopening is allowed up to the last moment of the 15 days, and not after")
    void reopenWindow() {
        Grievance grievance = resolvedAt(NOW.minus(Duration.ofDays(15)), 0);

        assertEquals(NOW, GrievanceRules.reopenUntil(grievance));
        assertTrue(GrievanceRules.canReopen(grievance, NOW));
        assertFalse(GrievanceRules.canReopen(grievance, NOW.plusMillis(1)));
    }

    @Test
    @DisplayName("Only resolved complaints reopened fewer than 2 times can be reopened")
    void reopenLimit() {
        assertTrue(GrievanceRules.canReopen(resolvedAt(NOW, 1), NOW));
        assertFalse(GrievanceRules.canReopen(resolvedAt(NOW, 2), NOW));

        Grievance rejected = resolvedAt(NOW, 0);
        rejected.setStatus(Status.REJECTED);
        assertNull(GrievanceRules.reopenUntil(rejected));
    }

    @Test
    @DisplayName("Only open complaints past their due date are overdue")
    void overdue() {
        Grievance grievance = open("A", Priority.MEDIUM, 16);
        assertTrue(GrievanceRules.isOverdue(grievance, NOW));
        assertFalse(GrievanceRules.isOverdue(open("B", Priority.MEDIUM, 15), NOW));

        grievance.setStatus(Status.RESOLVED);
        assertFalse(GrievanceRules.isOverdue(grievance, NOW));
    }

    @Test
    @DisplayName("The queue shows overdue first, then high priority, then the longest-waiting")
    void queueOrder() {
        List<String> order = Stream.of(
                        open("new-medium", Priority.MEDIUM, 1),
                        open("old-medium", Priority.MEDIUM, 9),
                        open("new-high", Priority.HIGH, 1),
                        open("overdue-medium", Priority.MEDIUM, 20),
                        open("overdue-high", Priority.HIGH, 16))
                .sorted(GrievanceRules.queueOrder(NOW))
                .map(Grievance::getTrackingId)
                .toList();

        assertEquals(List.of("overdue-high", "overdue-medium", "new-high", "old-medium", "new-medium"), order);
    }

    private Grievance resolvedAt(Instant resolvedAt, int reopenCount) {
        return Grievance.builder().status(Status.RESOLVED).resolvedAt(resolvedAt).reopenCount(reopenCount).build();
    }

    private Grievance open(String trackingId, Priority priority, int ageInDays) {
        Instant createdAt = NOW.minus(Duration.ofDays(ageInDays));
        return Grievance.builder().trackingId(trackingId).status(Status.PENDING).priority(priority)
                .createdAt(createdAt).dueAt(createdAt.plus(GrievanceRules.RESOLUTION_TARGET)).build();
    }
}
