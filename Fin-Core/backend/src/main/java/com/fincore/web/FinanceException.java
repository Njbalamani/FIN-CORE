package com.fincore.web;

import org.springframework.http.HttpStatus;

public class FinanceException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public FinanceException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static FinanceException badRequest(String message) {
        return new FinanceException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message);
    }

    public static FinanceException notFound(String message) {
        return new FinanceException(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }

    public static FinanceException conflict(String message) {
        return new FinanceException(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    public static FinanceException forbidden(String message) {
        return new FinanceException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
