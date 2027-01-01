package com.company.ecommerce.common.exception;

import com.company.ecommerce.common.events.EventHeaders;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.Instant;
import java.util.List;

/**
 * Centralized exception handling with one error body for every failure.
 *
 * <p>Extends {@link ResponseEntityExceptionHandler} so standard MVC errors (404, 405, 415, missing parameters)
 * keep their proper status instead of turning into 500. Spring Security exceptions are rethrown so the security
 * filter chain answers 401/403.</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String ACCESS_DENIED = "org.springframework.security.access.AccessDeniedException";
    private static final String AUTHENTICATION = "org.springframework.security.core.AuthenticationException";

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException ex, HttpServletRequest request) {
        ErrorCode code = ex.getCode();
        if (code.status() >= 500) {
            log.error("Business exception {}", code, ex);
        } else {
            log.info("Business exception {}: {}", code, ex.getMessage());
        }
        return ResponseEntity.status(code.status())
                .body(body(code.name(), code.status(), ex.getMessage(), request.getRequestURI(), List.of()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex,
                                                                   HttpServletRequest request) {
        List<ErrorResponse.FieldViolation> violations = ex.getConstraintViolations().stream()
                .map(v -> new ErrorResponse.FieldViolation(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        return ResponseEntity.badRequest().body(body(ErrorCode.VALIDATION_ERROR.name(), 400,
                "Request validation failed", request.getRequestURI(), violations));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) throws Exception {
        if (isSecurityException(ex)) {
            throw ex;
        }
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ResponseEntity.status(500).body(body(ErrorCode.INTERNAL_ERROR.name(), 500,
                "Internal server error", request.getRequestURI(), List.of()));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        List<ErrorResponse.FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new ErrorResponse.FieldViolation(e.getField(), e.getDefaultMessage()))
                .toList();
        return ResponseEntity.status(status).body(body(ErrorCode.VALIDATION_ERROR.name(), status.value(),
                "Request validation failed", path(request), violations));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        log.info("Malformed request: {}", ex.getMessage());
        return ResponseEntity.status(status).body(body(ErrorCode.VALIDATION_ERROR.name(), status.value(),
                "Malformed request", path(request), List.of()));
    }

    /** Every other standard MVC exception (404, 405, 415, missing parameter, type mismatch, ...). */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex,
                                                             @Nullable Object body,
                                                             HttpHeaders headers,
                                                             HttpStatusCode statusCode,
                                                             WebRequest request) {
        int value = statusCode.value();
        HttpStatus resolved = HttpStatus.resolve(value);
        String code = value == 400 ? ErrorCode.VALIDATION_ERROR.name()
                : resolved != null ? resolved.name() : "ERROR";
        String message = value >= 500 ? "Internal server error"
                : resolved != null ? resolved.getReasonPhrase() : "Request failed";
        if (value >= 500) {
            log.error("MVC exception", ex);
        }
        return ResponseEntity.status(statusCode).headers(headers)
                .body(body(code, value, message, path(request), List.of()));
    }

    private static ErrorResponse body(String code,
                                      int status,
                                      String message,
                                      String path,
                                      List<ErrorResponse.FieldViolation> violations) {
        return new ErrorResponse(Instant.now(), status, code, message, path,
                MDC.get(EventHeaders.MDC_CORRELATION_ID), violations);
    }

    private static String path(WebRequest request) {
        return request instanceof ServletWebRequest servletRequest
                ? servletRequest.getRequest().getRequestURI()
                : null;
    }

    /** Name-based so this module does not depend on Spring Security. */
    private static boolean isSecurityException(Throwable ex) {
        for (Class<?> type = ex.getClass(); type != null; type = type.getSuperclass()) {
            String name = type.getName();
            if (ACCESS_DENIED.equals(name) || AUTHENTICATION.equals(name)) {
                return true;
            }
        }
        return false;
    }
}
