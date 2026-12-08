package io.flagship.server.api;

import io.flagship.server.service.InvalidChangeException;
import io.flagship.server.service.NotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Map;

/** JSON errors for the REST API: 400 with every validation problem, 403, 404. */
@RestControllerAdvice(assignableTypes = AdminApiController.class)
public class ApiExceptionHandler {

    @ExceptionHandler(InvalidChangeException.class)
    ResponseEntity<Map<String, Object>> invalid(InvalidChangeException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "invalid change", "details", e.getErrors()));
    }

    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    ResponseEntity<Map<String, Object>> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("error", "bad request", "details",
                List.of(String.valueOf(e.getMessage()))));
    }

    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<Map<String, Object>> notFound(NotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
    ResponseEntity<Map<String, Object>> forbidden(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", String.valueOf(e.getMessage())));
    }
}
