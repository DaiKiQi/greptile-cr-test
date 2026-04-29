package com.example.util;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.regex.Pattern;

/**
 * Common validation utilities used across the application.
 */
public final class ValidationUtils {

    private static final Pattern UUID_PATTERN =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private static final Pattern ORDER_ID_PATTERN =
            Pattern.compile("^ORD-[A-Z0-9]{12}$");

    private static final Pattern PAYMENT_ID_PATTERN =
            Pattern.compile("^PAY-[A-Z0-9]{12}$");

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private static final int MAX_STRING_LENGTH = 1000;

    private ValidationUtils() {
        // Utility class
    }

    /**
     * Validates that a string is not null, not empty, and not blank.
     */
    public static void requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be null or blank");
        }
    }

    /**
     * Validates that a value is not null.
     */
    public static <T> T requireNonNull(T value, String fieldName) {
        if (value == null) {
            throw new IllegalArgumentException(fieldName + " must not be null");
        }
        return value;
    }

    /**
     * Validates that a collection is not null or empty.
     */
    public static <T> void requireNonEmpty(Collection<T> collection, String fieldName) {
        if (collection == null || collection.isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be null or empty");
        }
    }

    /**
     * Validates that a BigDecimal is positive.
     */
    public static void requirePositive(BigDecimal value, String fieldName) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(fieldName + " must be positive, got: " + value);
        }
    }

    /**
     * Validates that a BigDecimal is non-negative.
     */
    public static void requireNonNegative(BigDecimal value, String fieldName) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(fieldName + " must not be negative, got: " + value);
        }
    }

    /**
     * Validates that an integer is positive.
     */
    public static void requirePositive(int value, String fieldName) {
        if (value <= 0) {
            throw new IllegalArgumentException(fieldName + " must be positive, got: " + value);
        }
    }

    /**
     * Validates a BigDecimal range (inclusive).
     */
    public static void requireInRange(BigDecimal value, BigDecimal min, BigDecimal max,
                                       String fieldName) {
        requireNonNull(value, fieldName);
        if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
            throw new IllegalArgumentException(
                    fieldName + " must be between " + min + " and " + max + ", got: " + value);
        }
    }

    /**
     * Validates an order ID format.
     */
    public static boolean isValidOrderId(String orderId) {
        return orderId != null && ORDER_ID_PATTERN.matcher(orderId).matches();
    }

    /**
     * Validates a payment ID format.
     */
    public static boolean isValidPaymentId(String paymentId) {
        return paymentId != null && PAYMENT_ID_PATTERN.matcher(paymentId).matches();
    }

    /**
     * Validates a UUID format.
     */
    public static boolean isValidUuid(String uuid) {
        return uuid != null && UUID_PATTERN.matcher(uuid).matches();
    }

    /**
     * Validates an email address format.
     */
    public static boolean isValidEmail(String email) {
        return email != null && EMAIL_PATTERN.matcher(email).matches();
    }

    /**
     * Validates string length does not exceed the maximum.
     */
    public static void requireMaxLength(String value, int maxLength, String fieldName) {
        if (value != null && value.length() > maxLength) {
            throw new IllegalArgumentException(
                    fieldName + " must not exceed " + maxLength + " characters");
        }
    }

    /**
     * Sanitizes a string by trimming and limiting length.
     */
    public static String sanitizeString(String input) {
        if (input == null) {
            return null;
        }
        String trimmed = input.trim();
        if (trimmed.length() > MAX_STRING_LENGTH) {
            return trimmed.substring(0, MAX_STRING_LENGTH);
        }
        return trimmed;
    }
}
