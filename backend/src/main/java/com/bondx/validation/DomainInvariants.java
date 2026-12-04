package com.bondx.validation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;

/**
 * Shared domain invariant guards used by immutable domain models.
 * Separate from Jakarta Bean Validation used at the REST API DTO boundary.
 */
public final class DomainInvariants {

    private DomainInvariants() {
    }

    public static <T> T requireNonNull(T value, String fieldName) {
        if (value == null) {
            throw new DomainValidationException(fieldName + " must not be null");
        }
        return value;
    }

    public static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new DomainValidationException(fieldName + " must not be blank");
        }
        return value.trim();
    }

    public static String requireNonBlankIfPresent(String value, String fieldName) {
        if (value == null) {
            return null;
        }
        if (value.isBlank()) {
            throw new DomainValidationException(fieldName + " must not be blank when provided");
        }
        return value.trim();
    }

    public static BigDecimal requirePositive(BigDecimal value, String fieldName) {
        requireNonNull(value, fieldName);
        if (value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new DomainValidationException(fieldName + " must be strictly positive");
        }
        return value;
    }

    public static BigDecimal requireNonNegative(BigDecimal value, String fieldName) {
        requireNonNull(value, fieldName);
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new DomainValidationException(fieldName + " must not be negative");
        }
        return value;
    }

    public static LocalDate requireAfter(LocalDate target, LocalDate reference, String targetName, String referenceName) {
        requireNonNull(target, targetName);
        requireNonNull(reference, referenceName);
        if (!target.isAfter(reference)) {
            throw new DomainValidationException(targetName + " must be after " + referenceName);
        }
        return target;
    }

    public static LocalDate requireOnOrAfter(LocalDate target, LocalDate reference, String targetName, String referenceName) {
        requireNonNull(target, targetName);
        requireNonNull(reference, referenceName);
        if (target.isBefore(reference)) {
            throw new DomainValidationException(targetName + " must not be before " + referenceName);
        }
        return target;
    }

    public static <C extends Collection<?>> C requireNonEmpty(C collection, String fieldName) {
        requireNonNull(collection, fieldName);
        if (collection.isEmpty()) {
            throw new DomainValidationException(fieldName + " must not be empty");
        }
        return collection;
    }
}
