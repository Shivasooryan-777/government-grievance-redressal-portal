package com.college.grievanceportal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Page;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {
    private boolean success;
    private String message;
    private T data;

    /** Present only when the client asked for one page of a list. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private PagingDto paging;

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public T getData() { return data; }
    public void setData(T data) { this.data = data; }
    public PagingDto getPaging() { return paging; }
    public void setPaging(PagingDto paging) { this.paging = paging; }

    public static <T> Builder<T> builder() { return new Builder<>(); }
    public static class Builder<T> {
        private final ApiResponse<T> value = new ApiResponse<>();
        public Builder<T> success(boolean success) { value.success = success; return this; }
        public Builder<T> message(String message) { value.message = message; return this; }
        public Builder<T> data(T data) { value.data = data; return this; }
        public ApiResponse<T> build() { return value; }
    }

    public static <T> ApiResponse<T> success(String message, T data) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .build();
    }

    /** Wraps a list, with its paging details if only one page was requested. */
    public static <T> ApiResponse<List<T>> list(String message, Page<T> page) {
        ApiResponse<List<T>> response = success(message, page.getContent());
        if (page.getPageable().isPaged()) {
            response.setPaging(PagingDto.of(page));
        }
        return response;
    }

    public static <T> ApiResponse<T> error(String message) {
        return ApiResponse.<T>builder()
                .success(false)
                .message(message)
                .data(null)
                .build();
    }
}