package com.college.grievanceportal.controller;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Turns the optional "page" and "size" query parameters into a page request.
 */
final class PageRequests {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final int MAX_PAGE = 1_000_000;

    private PageRequests() {
    }

    /**
     * @return the requested page, or the whole list when neither parameter is given
     */
    static Pageable of(Integer page, Integer size) {
        if (page == null && size == null) {
            return Pageable.unpaged();
        }
        int pageNumber = page == null ? 0 : page;
        int pageSize = size == null ? DEFAULT_SIZE : size;
        if (pageNumber < 0 || pageNumber > MAX_PAGE) {
            throw new IllegalArgumentException("Page must be between 0 and " + MAX_PAGE);
        }
        if (pageSize < 1 || pageSize > MAX_SIZE) {
            throw new IllegalArgumentException("Size must be between 1 and " + MAX_SIZE);
        }
        return PageRequest.of(pageNumber, pageSize);
    }
}
