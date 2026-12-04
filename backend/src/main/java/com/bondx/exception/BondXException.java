package com.bondx.exception;

import org.springframework.http.HttpStatus;

/**
 * Base runtime exception for controlled BondX domain and application errors.
 */
public class BondXException extends RuntimeException {

    private final HttpStatus status;

    public BondXException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
