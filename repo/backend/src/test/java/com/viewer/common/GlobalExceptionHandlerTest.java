package com.viewer.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void apiExceptionKeepsStatusAndCode() {
        ApiException ex = new ApiException(HttpStatus.LOCKED, "account_locked", "nope");
        ResponseEntity<ApiError> response = handler.handleApi(ex);

        assertEquals(423, response.getStatusCode().value());
        ApiError body = response.getBody();
        assertNotNull(body);
        assertEquals("account_locked", body.error());
        assertEquals("nope", body.message());
    }

    @Test
    void validationErrorCollectsFieldMessages() {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "target");
        binding.addError(new FieldError("target", "username", "must not be blank"));

        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        when(ex.getBindingResult()).thenReturn(binding);

        ResponseEntity<ApiError> response = handler.handleValidation(ex);

        assertEquals(400, response.getStatusCode().value());
        ApiError body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCodes.VALIDATION_FAILED, body.error());
        Map<String, Object> details = body.details();
        assertEquals("must not be blank", details.get("username"));
    }

    @Test
    void malformedJsonYieldsValidationFailed() {
        HttpInputMessage inputMessage = mock(HttpInputMessage.class);
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException("bad json", inputMessage);
        ResponseEntity<ApiError> response = handler.handleUnreadable(ex);

        assertEquals(400, response.getStatusCode().value());
        ApiError body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCodes.VALIDATION_FAILED, body.error());
    }

    @Test
    void accessDeniedYieldsForbidden() {
        // AccessDeniedException is the stable parent of Spring Security's
        // authorization-denied hierarchy and has a simple (String) constructor
        // in every Spring Security version. The handler catches this type and
        // so also catches its subtypes like AuthorizationDeniedException.
        AccessDeniedException denied = new AccessDeniedException("no");
        ResponseEntity<ApiError> response = handler.handleAccessDenied(denied);

        assertEquals(403, response.getStatusCode().value());
        ApiError body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCodes.FORBIDDEN, body.error());
    }

    @Test
    void missingServletParameterYieldsDeterministic400() {
        MissingServletRequestParameterException ex = new MissingServletRequestParameterException(
            "files", "MultipartFile[]");
        ResponseEntity<ApiError> response = handler.handleMissingParam(ex);

        assertEquals(400, response.getStatusCode().value());
        ApiError body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCodes.VALIDATION_FAILED, body.error());
        assertTrue(body.message().contains("files"));
        assertEquals("files", body.details().get("parameter"));
    }

    @Test
    void multipartExceptionYields400ValidationFailed() {
        ResponseEntity<ApiError> response = handler.handleMultipart(new MultipartException("no multipart"));

        assertEquals(400, response.getStatusCode().value());
        ApiError body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCodes.VALIDATION_FAILED, body.error());
    }

    @Test
    void methodArgumentTypeMismatchYields400() {
        MethodArgumentTypeMismatchException ex = mock(MethodArgumentTypeMismatchException.class);
        when(ex.getName()).thenReturn("projectId");

        ResponseEntity<ApiError> response = handler.handleTypeMismatch(ex);

        assertEquals(400, response.getStatusCode().value());
        ApiError body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCodes.VALIDATION_FAILED, body.error());
        assertEquals("projectId", body.details().get("parameter"));
    }

    @Test
    void genericExceptionYields500InternalError() {
        ResponseEntity<ApiError> response = handler.handleGeneric(new RuntimeException("boom"));

        assertEquals(500, response.getStatusCode().value());
        ApiError body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCodes.INTERNAL_ERROR, body.error());
    }
}
