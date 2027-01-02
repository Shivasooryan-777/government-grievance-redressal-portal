package com.college.grievanceportal.exception;

import com.college.grievanceportal.dto.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.HashMap;
import java.util.Map;

/**
 * Global exception handler providing uniform error responses across all REST endpoints.
 * Wraps all error payloads inside the standard { success, data, message } envelope.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    /**
     * Handles DTO validation failures triggered by @Valid annotations.
     * Extracts clear field-level error messages into a map within the standard envelope.
     *
     * @param ex the validation exception
     * @return 400 Bad Request with field-level errors in the data payload
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            if (error instanceof FieldError fieldError) {
                errors.put(fieldError.getField(), fieldError.getDefaultMessage());
            } else {
                errors.put(error.getObjectName(), error.getDefaultMessage());
            }
        });
        
        log.warn("Validation failed for request: {}", errors);

        ApiResponse<Map<String, String>> response = ApiResponse.<Map<String, String>>builder()
                .success(false)
                .message("Validation failed")
                .data(errors)
                .build();
                
        return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
    }

    /**
     * Handles invalid authentication credentials during login.
     *
     * @param ex the bad credentials exception
     * @return 401 Unauthorized
     */
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadCredentials(BadCredentialsException ex) {
        log.warn("Authentication failed: Bad credentials provided");
        return new ResponseEntity<>(ApiResponse.error("Invalid email or password"), HttpStatus.UNAUTHORIZED);
    }

    /**
     * Handles requests missing valid authentication credentials.
     *
     * @param ex the authentication exception
     * @return 401 Unauthorized
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthenticationException(AuthenticationException ex) {
        log.warn("Authentication required or token invalid: {}", ex.getMessage());
        return new ResponseEntity<>(ApiResponse.error("Authentication is required"), HttpStatus.UNAUTHORIZED);
    }

    /**
     * Handles role or departmental authorization failures.
     *
     * @param ex the access denied exception
     * @return 403 Forbidden with the specific authorization error message
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        String message = (ex.getMessage() != null && !ex.getMessage().isBlank())
                ? ex.getMessage()
                : "You are not authorized to perform this action";
        log.warn("Access denied: {}", message);
        return new ResponseEntity<>(ApiResponse.error(message), HttpStatus.FORBIDDEN);
    }

    /**
     * Handles malformed JSON payloads or invalid JSON values.
     *
     * @param ex the HTTP message not readable exception
     * @return 400 Bad Request
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        log.warn("Malformed JSON request received: {}", ex.getMessage());
        return new ResponseEntity<>(ApiResponse.error("Malformed JSON request or invalid data format"), HttpStatus.BAD_REQUEST);
    }

    /**
     * Handles parameter or path variable type mismatches.
     *
     * @param ex the type mismatch exception
     * @return 400 Bad Request
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("Method argument type mismatch for parameter '{}': {}", ex.getName(), ex.getMessage());
        return new ResponseEntity<>(ApiResponse.error("Invalid parameter: " + ex.getName()), HttpStatus.BAD_REQUEST);
    }

    /**
     * Handles standard business logic validation failures.
     *
     * @param ex the illegal argument exception
     * @return 400 Bad Request
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        log.warn("Business logic validation error: {}", ex.getMessage());
        return new ResponseEntity<>(ApiResponse.error(ex.getMessage()), HttpStatus.BAD_REQUEST);
    }

    /**
     * Handles resource not found exceptions (e.g. invalid tracking ID, feedback not found).
     *
     * @param ex the resource not found exception
     * @return 404 Not Found wrapped in the standard API response envelope
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleResourceNotFound(ResourceNotFoundException ex) {
        log.warn("Requested resource not found: {}", ex.getMessage());
        return new ResponseEntity<>(ApiResponse.error(ex.getMessage()), HttpStatus.NOT_FOUND);
    }

    /**
     * Handles two people changing the same record at the same moment.
     *
     * @param ex the optimistic locking exception
     * @return 409 Conflict
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Void>> handleSimultaneousUpdate(OptimisticLockingFailureException ex) {
        log.warn("Simultaneous update rejected: {}", ex.getMessage());
        return new ResponseEntity<>(
                ApiResponse.error("Someone else just updated this. Refresh the page and try again"), HttpStatus.CONFLICT);
    }

    /**
     * Handles the same data being saved twice, for example by a double-click.
     *
     * @param ex the integrity violation exception
     * @return 409 Conflict
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDuplicate(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return new ResponseEntity<>(
                ApiResponse.error("This could not be saved because it may already exist. Refresh the page and check"),
                HttpStatus.CONFLICT);
    }

    /**
     * Handles someone who has entered too many wrong passwords.
     *
     * @param ex the exception carrying how long to wait
     * @return 429 Too Many Requests
     */
    @ExceptionHandler(TooManyAttemptsException.class)
    public ResponseEntity<ApiResponse<Void>> handleTooManyAttempts(TooManyAttemptsException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfter().toSeconds() + 1))
                .body(ApiResponse.error(ex.getMessage()));
    }

    /**
     * Handles the database being out of reach, for example while it is restarting.
     *
     * @param ex the connection exception
     * @return 503 Service Unavailable
     */
    @ExceptionHandler({CannotCreateTransactionException.class, DataAccessResourceFailureException.class})
    public ResponseEntity<ApiResponse<Void>> handleDatabaseUnavailable(Exception ex) {
        log.error("Database is unavailable: ", ex);
        return new ResponseEntity<>(
                ApiResponse.error("The service is temporarily unavailable. Please try again in a few minutes"),
                HttpStatus.SERVICE_UNAVAILABLE);
    }

    /**
     * Catch-all handler for unexpected internal exceptions.
     * Logs the stack trace via SLF4J and returns a sanitized error envelope.
     * Requests Spring itself refuses (unknown address, wrong method or content type) keep their own 4xx status.
     *
     * @param ex the unhandled exception
     * @return 500 Internal Server Error, or the 4xx status of a refused request
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGlobalException(Exception ex) {
        if (ex instanceof ErrorResponse refused && refused.getStatusCode().is4xxClientError()) {
            log.warn("Request refused: {}", ex.getMessage());
            String message = refused.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)
                    ? "This address does not exist"
                    : "This request is not supported";
            return ResponseEntity.status(refused.getStatusCode()).headers(refused.getHeaders())
                    .body(ApiResponse.error(message));
        }
        log.error("Unhandled server exception caught in GlobalExceptionHandler: ", ex);
        return new ResponseEntity<>(ApiResponse.error("An internal server error occurred"), HttpStatus.INTERNAL_SERVER_ERROR);
    }
}