package com.athleticaos.backend.exceptions;

import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.server.ResponseStatusException;
import java.util.Set;

@RestControllerAdvice
@lombok.extern.slf4j.Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleEntityNotFound(EntityNotFoundException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalState(IllegalStateException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
    }

    @ExceptionHandler(NullPointerException.class)
    public ResponseEntity<ErrorResponse> handleNullPointerException(NullPointerException ex,
            HttpServletRequest request) {
        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.error("NullPointerException occurred [correlationId={}]: ", correlationId, ex);
        return buildResponseDetailed(HttpStatus.INTERNAL_SERVER_ERROR,
                "A system error occurred (Null Reference). Please contact support with reference ID: " + correlationId,
                correlationId, request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationErrors(MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        var fieldError = ex.getBindingResult().getFieldError();
        String message = fieldError != null
                ? String.format("Validation error: %s - %s", fieldError.getField(), fieldError.getDefaultMessage())
                : "Validation error";
        return buildResponse(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleHandlerMethodValidation(
            HandlerMethodValidationException ex,
            HttpServletRequest request) {
        List<String> errors = new ArrayList<>();
        for (var result : ex.getParameterValidationResults()) {
            if (result instanceof ParameterErrors paramErrors) {
                Integer index = paramErrors.getContainerIndex();
                for (var error : paramErrors.getAllErrors()) {
                    String prefix = (index != null) ? String.format("Row %d: ", index + 1) : "";
                    if (error instanceof FieldError fe) {
                        errors.add(String.format("%s%s - %s", prefix, fe.getField(), fe.getDefaultMessage()));
                    } else if (error.getDefaultMessage() != null) {
                        errors.add(String.format("%s%s", prefix, error.getDefaultMessage()));
                    }
                }
            } else {
                for (var resolvable : result.getResolvableErrors()) {
                    if (resolvable instanceof FieldError fe) {
                        errors.add(String.format("%s - %s", fe.getField(), fe.getDefaultMessage()));
                    } else if (resolvable.getDefaultMessage() != null) {
                        errors.add(resolvable.getDefaultMessage());
                    }
                }
            }
        }
        String message = errors.isEmpty() ? "Validation failure" : String.join(", ", errors);
        return buildResponse(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingServletRequestParameter(
            MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        String message = String.format("Required request parameter '%s' is missing", ex.getParameterName());
        return buildResponse(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.FORBIDDEN, "Access denied", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
            DataIntegrityViolationException ex,
            HttpServletRequest request) {
        String sqlState = extractSqlState(ex);
        String constraintName = extractConstraintName(ex);

        HttpStatus status;
        String message;
        String errorCode = null;

        if ("23505".equals(sqlState)) {
            status = HttpStatus.CONFLICT;
            boolean isEmailConstraint = constraintName != null
                    && constraintName.toLowerCase(Locale.ROOT).contains("email");
            boolean isMatchVenueNumberConstraint = "uq_matches_tournament_venue_id_match_number".equals(constraintName);

            if (isEmailConstraint) {
                message = "A person with this email already exists.";
                errorCode = "DUPLICATE_EMAIL";
            } else if (isMatchVenueNumberConstraint) {
                message = "Match number conflict at the selected venue. Please try again.";
                errorCode = "MATCH_NUMBER_CONFLICT";
            } else {
                message = "A record with this identifier already exists.";
            }
        } else if ("23502".equals(sqlState)) {
            status = HttpStatus.BAD_REQUEST;
            message = "Required data is missing or invalid.";
        } else if ("23514".equals(sqlState) || "23513".equals(sqlState)) {
            status = HttpStatus.BAD_REQUEST;
            message = "Data validation constraint violated.";
        } else {
            status = HttpStatus.CONFLICT;
            message = "Database constraint violation.";
        }

        return buildResponseDetailed(status, message, errorCode, request);
    }

    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateEmail(DuplicateEmailException ex, HttpServletRequest request) {
        return buildResponseDetailed(HttpStatus.CONFLICT, "A person with this email already exists.", "DUPLICATE_EMAIL", request);
    }

    @ExceptionHandler(EmailRequiredException.class)
    public ResponseEntity<ErrorResponse> handleEmailRequired(EmailRequiredException ex, HttpServletRequest request) {
        return buildResponseDetailed(HttpStatus.BAD_REQUEST, ex.getMessage(), "EMAIL_REQUIRED", request);
    }

    @ExceptionHandler(PossibleDuplicatePersonException.class)
    public ResponseEntity<com.athleticaos.backend.dtos.person.PossibleDuplicateErrorResponse> handlePossibleDuplicatePerson(
            PossibleDuplicatePersonException ex, HttpServletRequest request) {
        com.athleticaos.backend.dtos.person.PossibleDuplicateErrorResponse error = new com.athleticaos.backend.dtos.person.PossibleDuplicateErrorResponse(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                "A person with the same name, date of birth and gender already exists.",
                null,
                "POSSIBLE_DUPLICATE_PERSON",
                request != null ? request.getRequestURI() : null,
                LocalDateTime.now(),
                ex.getMatches(),
                ex.getOtherOrganisationMatches()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(RecordVerificationNotAllowedException.class)
    public ResponseEntity<ErrorResponse> handleRecordVerificationNotAllowed(
            RecordVerificationNotAllowedException ex, HttpServletRequest request) {
        return buildResponseDetailed(HttpStatus.CONFLICT, ex.getMessage(),
                "RECORD_VERIFICATION_NOT_ALLOWED", request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFound(NoResourceFoundException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_FOUND, "Resource not found", request);
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoHandlerFound(NoHandlerFoundException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_FOUND, "Resource not found", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex,
            HttpServletRequest request) {
        Set<HttpMethod> supported = ex.getSupportedHttpMethods();
        HttpHeaders headers = new HttpHeaders();
        if (supported != null && !supported.isEmpty()) {
            headers.setAllow(supported);
        }
        ErrorResponse error = new ErrorResponse(
                HttpStatus.METHOD_NOT_ALLOWED.value(),
                HttpStatus.METHOD_NOT_ALLOWED.getReasonPhrase(),
                ex.getMessage(),
                null,
                null,
                request != null ? request.getRequestURI() : null,
                LocalDateTime.now());
        return new ResponseEntity<>(error, headers, HttpStatus.METHOD_NOT_ALLOWED);
    }

    /**
     * The request body could not be read: malformed JSON, or a value of the wrong shape such as a
     * date of birth typed as "21996-07-27". Without this the catch-all answered with a 500
     * "unexpected error" and a support reference, for what is a typing mistake (prod ref 48f1831f).
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleMessageNotReadable(
            HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        String field = null;
        if (ex.getCause() instanceof com.fasterxml.jackson.databind.JsonMappingException jme && !jme.getPath().isEmpty()) {
            field = jme.getPath().get(jme.getPath().size() - 1).getFieldName();
        }
        String message;
        if ("dob".equals(field)) {
            message = "Date of birth is not a valid date. Use a real date with a 4-digit year.";
        } else if (field != null) {
            message = String.format("The value for '%s' is not valid.", field);
        } else {
            message = "The request could not be read. Check the values you entered and try again.";
        }
        return buildResponse(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentTypeMismatch(
            MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        String message = String.format("Invalid value for parameter '%s'", ex.getName());
        return buildResponse(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex,
            HttpServletRequest request) {
        return buildResponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ex.getMessage(), request);
    }

    @ExceptionHandler(org.apache.catalina.connector.ClientAbortException.class)
    public void handleClientAbort(Exception ex, HttpServletRequest request) {
        String method = request != null ? request.getMethod() : "UNKNOWN";
        String path = request != null ? request.getRequestURI() : "UNKNOWN";
        log.debug("Client aborted request [{} {}]", method, path, ex);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatusException(
            ResponseStatusException ex,
            HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        String reasonPhrase = status != null ? status.getReasonPhrase() : ex.getStatusCode().toString();
        String message = ex.getReason() != null ? ex.getReason() : reasonPhrase;
        ErrorResponse error = new ErrorResponse(
                ex.getStatusCode().value(),
                reasonPhrase,
                message,
                null,
                null,
                request != null ? request.getRequestURI() : null,
                LocalDateTime.now());
        return new ResponseEntity<>(error, ex.getStatusCode());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneral(Exception ex, HttpServletRequest request) {
        if (isClientAbort(ex)) {
            String method = request != null ? request.getMethod() : "UNKNOWN";
            String path = request != null ? request.getRequestURI() : "UNKNOWN";
            log.debug("Client aborted request [{} {}]", method, path, ex);
            return null;
        }
        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.error("Unexpected error occurred [correlationId={}]: ", correlationId, ex);
        String message = "An unexpected error occurred. Please contact support with reference ID: " + correlationId;
        return buildResponseDetailed(HttpStatus.INTERNAL_SERVER_ERROR, message, correlationId, request);
    }

    private boolean isClientAbort(Throwable t) {
        while (t != null) {
            if (t instanceof org.apache.catalina.connector.ClientAbortException) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    private String extractSqlState(DataIntegrityViolationException ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ConstraintViolationException cve) {
                if (cve.getSQLState() != null && !cve.getSQLState().isBlank()) {
                    return cve.getSQLState();
                }
            }
            if (current instanceof SQLException sqle) {
                if (sqle.getSQLState() != null && !sqle.getSQLState().isBlank()) {
                    return sqle.getSQLState();
                }
            }
            current = current.getCause();
        }
        return null;
    }

    private String extractConstraintName(DataIntegrityViolationException ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ConstraintViolationException cve) {
                if (cve.getConstraintName() != null && !cve.getConstraintName().isBlank()) {
                    return cve.getConstraintName().toLowerCase(Locale.ROOT);
                }
            }
            current = current.getCause();
        }
        return null;
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String message, HttpServletRequest request) {
        return buildResponseDetailed(status, message, null, request);
    }

    private ResponseEntity<ErrorResponse> buildResponseDetailed(HttpStatus status, String message, String errorCode,
            HttpServletRequest request) {
        ErrorResponse error = new ErrorResponse(
                status.value(),
                status.getReasonPhrase(),
                message,
                null,
                errorCode,
                request != null ? request.getRequestURI() : null,
                LocalDateTime.now());
        return ResponseEntity.status(status)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(error);
    }
}
