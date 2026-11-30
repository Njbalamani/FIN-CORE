package com.fincore.web;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(FinanceException.class)
    public ResponseEntity<ErrorResponse> handleFinance(FinanceException exception) {
        return ResponseEntity.status(exception.status()).body(new ErrorResponse(Instant.now(), exception.status().value(),
                exception.code(), exception.getMessage(), Map.of()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException exception) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (ConstraintViolation<?> violation : exception.getConstraintViolations()) {
            errors.put(violation.getPropertyPath().toString(), violation.getMessage());
        }
        return badRequest("Request validation failed", errors);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleIntegrity(DataIntegrityViolationException exception) {
        String sqlState = findSqlState(exception);
        if ("23502".equals(sqlState) || "23514".equals(sqlState)) {
            return badRequest("Request violates a database constraint", Map.of());
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(Instant.now(), 409, "CONFLICT",
                "A record with the same unique key already exists", Map.of()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccess(AccessDeniedException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ErrorResponse(Instant.now(), 403, "FORBIDDEN",
                "Access denied for your role", Map.of()));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(Instant.now(), 401,
                "UNAUTHORIZED", "Invalid username or password", Map.of()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception) {
        String correlationId = UUID.randomUUID().toString();
        logger.error("Unhandled exception [correlationId={}]", correlationId, exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ErrorResponse(Instant.now(), 500,
                "INTERNAL_ERROR", "Unexpected server error", Map.of("correlationId", correlationId)));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        int status = statusCode.value();
        Map<String, String> errors = new LinkedHashMap<>();
        if (exception instanceof MethodArgumentNotValidException validation) {
            validation.getBindingResult().getFieldErrors()
                    .forEach(error -> errors.put(error.getField(),
                            error.getDefaultMessage() == null ? "Invalid value" : error.getDefaultMessage()));
            validation.getBindingResult().getGlobalErrors()
                    .forEach(error -> errors.put(error.getObjectName(),
                            error.getDefaultMessage() == null ? "Invalid value" : error.getDefaultMessage()));
        } else if (exception instanceof MissingServletRequestParameterException missing) {
            errors.put(missing.getParameterName(), "Required parameter is missing");
        } else if (exception instanceof MethodArgumentTypeMismatchException mismatch) {
            errors.put(mismatch.getName(), "Invalid value");
        } else if (exception instanceof TypeMismatchException mismatch) {
            String property = mismatch.getPropertyName();
            errors.put(property == null ? "request" : property, "Invalid value");
        } else if (exception instanceof HttpMessageNotReadableException) {
            errors.put("body", "Malformed request body");
        }
        ErrorResponse error = new ErrorResponse(Instant.now(), status,
                status == 400 ? "VALIDATION_ERROR" : "REQUEST_ERROR",
                status == 400 ? "Request validation failed" : "Request could not be processed", errors);
        return new ResponseEntity<>(error, headers, statusCode);
    }

    private ResponseEntity<ErrorResponse> badRequest(String message, Map<String, String> errors) {
        return ResponseEntity.badRequest().body(new ErrorResponse(Instant.now(), 400, "VALIDATION_ERROR", message, errors));
    }

    private String findSqlState(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException) {
                return sqlException.getSQLState();
            }
            current = current.getCause();
        }
        return null;
    }

    public record ErrorResponse(Instant timestamp, int status, String error, String message,
                                Map<String, String> validationErrors) {
    }
}
