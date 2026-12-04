package com.bondx.validation;

/**
 * Pure Java exception thrown when a domain entity or value object invariant is violated.
 * Kept independent of Spring and web frameworks so {@code com.bondx.model} and
 * {@code com.bondx.engine} remain framework-agnostic.
 */
public class DomainValidationException extends IllegalArgumentException {

    public DomainValidationException(String message) {
        super(message);
    }
}
