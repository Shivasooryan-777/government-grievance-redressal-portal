package com.college.grievanceportal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TransferRequestDto(
        @NotNull(message = "Choose a department")
        Long departmentId,

        @NotBlank(message = "Give a reason for the transfer")
        @Size(max = 1000, message = "Reason must be 1000 characters or fewer")
        String reason
) {
}
