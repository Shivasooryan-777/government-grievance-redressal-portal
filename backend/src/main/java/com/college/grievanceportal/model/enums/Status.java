package com.college.grievanceportal.model.enums;

/**
 * Represents the current processing status of a Grievance.
 */
public enum Status {
    PENDING,
    IN_PROGRESS,
    RESOLVED,
    REJECTED;

    public boolean isOpen() {
        return this == PENDING || this == IN_PROGRESS;
    }

    /**
     * Officers only move a complaint forward. Resolved and rejected are final for them;
     * only the citizen can reopen a resolved complaint.
     */
    public boolean canOfficerChangeTo(Status next) {
        return switch (this) {
            case PENDING -> next == IN_PROGRESS || next == RESOLVED || next == REJECTED;
            case IN_PROGRESS -> next == RESOLVED || next == REJECTED;
            case RESOLVED, REJECTED -> false;
        };
    }
}