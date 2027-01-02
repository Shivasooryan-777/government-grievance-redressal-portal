package com.college.grievanceportal.dto;

import com.college.grievanceportal.model.enums.HistoryEvent;
import com.college.grievanceportal.model.enums.Status;

import java.time.Instant;

/**
 * One dated step in a complaint's history.
 *
 * @param by      "CITIZEN" or "OFFICER"
 * @param message what the person wrote; null for the filing step
 */
public record HistoryEntryDto(
        HistoryEvent event,
        Status fromStatus,
        Status toStatus,
        String message,
        String actionTaken,
        String by,
        Instant at
) {
}
