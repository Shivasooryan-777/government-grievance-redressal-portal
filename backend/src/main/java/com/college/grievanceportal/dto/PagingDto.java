package com.college.grievanceportal.dto;

import org.springframework.data.domain.Page;

/**
 * Tells the client which page of a list it received and how much there is in total.
 *
 * @param page the page number, starting at 0
 */
public record PagingDto(int page, int size, long totalItems, int totalPages) {

    public static PagingDto of(Page<?> page) {
        return new PagingDto(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
