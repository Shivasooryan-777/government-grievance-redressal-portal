package com.college.grievanceportal.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Reopens a resolved complaint.
 *
 * @param rating needed only if this resolution has not been rated yet
 */
public record ReopenRequestDto(
        @NotBlank(message = "Tell the department what is still wrong")
        @Size(max = 1000, message = "Reason must be 1000 characters or fewer")
        String reason,

        @Min(value = 1, message = "Rating must be between 1 and 5")
        @Max(value = 5, message = "Rating must be between 1 and 5")
        Integer rating
) {
}
