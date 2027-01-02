package com.college.grievanceportal.dto;

import com.college.grievanceportal.model.enums.Priority;
import jakarta.validation.constraints.NotNull;

public record PriorityUpdateDto(
        @NotNull(message = "Priority is required")
        Priority priority
) {
}
