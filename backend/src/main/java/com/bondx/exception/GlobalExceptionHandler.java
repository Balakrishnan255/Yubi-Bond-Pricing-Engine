package com.bondx.exception;

import com.bondx.engine.marketdata.MarketDataImportException;
import com.bondx.engine.marketdata.MarketDataRowError;
import com.bondx.validation.DomainValidationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Centralized REST exception handler translating application and validation failures
 * into structured {@link ApiErrorResponse} payloads without leaking internal stack traces.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Handles controlled {@link BondXException} failures using the exception's HTTP status.
     */
    @ExceptionHandler(BondXException.class)
    public ResponseEntity<ApiErrorResponse> handleBondXException(
            BondXException ex,
            HttpServletRequest request) {
        return buildResponse(ex.getStatus(), ex.getMessage(), request.getRequestURI(), Collections.emptyMap());
    }

    /**
     * Handles Jakarta Bean Validation failures on request payloads.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationException(
            MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Request validation failed",
                request.getRequestURI(),
                fieldErrors
        );
    }

    /**
     * Handles malformed or unreadable JSON request bodies.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableMessage(
            HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Malformed request payload",
                request.getRequestURI(),
                Collections.emptyMap()
        );
    }

    /**
     * Handles pure Java domain validation errors without leaking stack traces.
     */
    @ExceptionHandler(DomainValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleDomainValidationException(
            DomainValidationException ex,
            HttpServletRequest request) {
        String message = (ex.getMessage() == null || ex.getMessage().isBlank())
                ? "Domain validation failed"
                : ex.getMessage();
        return buildResponse(HttpStatus.BAD_REQUEST, message, request.getRequestURI(), Collections.emptyMap());
    }

    /**
     * Handles all-or-nothing market data CSV import validation errors with per-row field diagnostics.
     */
    @ExceptionHandler(MarketDataImportException.class)
    public ResponseEntity<ApiErrorResponse> handleMarketDataImportException(
            MarketDataImportException ex,
            HttpServletRequest request) {
        Map<String, String> rowErrors = new LinkedHashMap<>();
        for (MarketDataRowError rowError : ex.getErrors()) {
            String key = "row[" + rowError.rowNumber() + "]." + rowError.field();
            rowErrors.putIfAbsent(key, rowError.message());
        }
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Market data import validation failed",
                request.getRequestURI(),
                rowErrors
        );
    }

    /**
     * Handles database unique/constraint conflicts safely without exposing SQL internals.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(
            DataIntegrityViolationException ex,
            HttpServletRequest request) {
        log.warn("Persistence constraint conflict on path {}", request.getRequestURI());
        return buildResponse(
                HttpStatus.CONFLICT,
                "Resource conflict or duplicate identifier",
                request.getRequestURI(),
                Collections.emptyMap()
        );
    }

    /**
     * Handles Jakarta validation failures on controller path variables and query parameters (Spring 6.1+).
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleHandlerMethodValidation(
            HandlerMethodValidationException ex,
            HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (ParameterValidationResult result : ex.getValueResults()) {
            String paramName = result.getMethodParameter().getParameterName();
            if (paramName == null || paramName.isBlank()) {
                paramName = "parameter";
            }
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                fieldErrors.putIfAbsent(paramName, error.getDefaultMessage());
            }
        }
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Request validation failed",
                request.getRequestURI(),
                fieldErrors
        );
    }

    /**
     * Handles {@link ConstraintViolationException} raised on validated controller parameters.
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(
            ConstraintViolationException ex,
            HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            String leafName = extractLeafParameterName(violation.getPropertyPath());
            fieldErrors.putIfAbsent(leafName, violation.getMessage());
        }
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Request validation failed",
                request.getRequestURI(),
                fieldErrors
        );
    }

    /**
     * Handles query or path type conversion errors without leaking Java type names.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodArgumentTypeMismatch(
            MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        String paramName = ex.getName();
        Map<String, String> fieldErrors = Map.of(paramName, "Invalid value for parameter '" + paramName + "'");
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Invalid request parameter",
                request.getRequestURI(),
                fieldErrors
        );
    }

    /**
     * Handles missing required query parameters.
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingRequestParam(
            MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        Map<String, String> fieldErrors = Map.of(
                ex.getParameterName(),
                "Required parameter '" + ex.getParameterName() + "' is missing"
        );
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Missing required request parameter",
                request.getRequestURI(),
                fieldErrors
        );
    }

    /**
     * Handles missing or malformed multipart file uploads cleanly.
     */
    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    public ResponseEntity<ApiErrorResponse> handleMultipartError(
            Exception ex,
            HttpServletRequest request) {
        Map<String, String> fieldErrors = Collections.emptyMap();
        String message = "Invalid multipart upload request";
        if (ex instanceof MissingServletRequestPartException missingPart) {
            fieldErrors = Map.of(
                    missingPart.getRequestPartName(),
                    "Required upload part '" + missingPart.getRequestPartName() + "' is missing"
            );
            message = "Missing required upload part";
        }
        return buildResponse(HttpStatus.BAD_REQUEST, message, request.getRequestURI(), fieldErrors);
    }

    /**
     * Handles unsupported request Content-Type headers.
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex,
            HttpServletRequest request) {
        return buildResponse(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Unsupported media type",
                request.getRequestURI(),
                Collections.emptyMap()
        );
    }

    /**
     * Handles unsupported HTTP methods on valid routes.
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex,
            HttpServletRequest request) {
        return buildResponse(
                HttpStatus.METHOD_NOT_ALLOWED,
                "HTTP method not supported for this endpoint",
                request.getRequestURI(),
                Collections.emptyMap()
        );
    }

    /**
     * Handles unmapped routes consistently using {@link ApiErrorResponse}.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoResourceFound(
            NoResourceFoundException ex,
            HttpServletRequest request) {
        return buildResponse(
                HttpStatus.NOT_FOUND,
                "Resource not found",
                request.getRequestURI(),
                Collections.emptyMap()
        );
    }

    private static String extractLeafParameterName(Path propertyPath) {
        if (propertyPath == null) {
            return "parameter";
        }
        String last = "parameter";
        for (Path.Node node : propertyPath) {
            if (node.getName() != null && !node.getName().isBlank()) {
                last = node.getName();
            }
        }
        return last;
    }

    /**
     * Fallback handler for unexpected server errors.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpectedException(
            Exception ex,
            HttpServletRequest request) {
        log.error("Unhandled exception on path {}", request.getRequestURI(), ex);
        return buildResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected internal error occurred",
                request.getRequestURI(),
                Collections.emptyMap()
        );
    }

    private ResponseEntity<ApiErrorResponse> buildResponse(
            HttpStatus status,
            String message,
            String path,
            Map<String, String> fieldErrors) {
        ApiErrorResponse body = new ApiErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                path,
                fieldErrors
        );
        return ResponseEntity.status(status).body(body);
    }
}
