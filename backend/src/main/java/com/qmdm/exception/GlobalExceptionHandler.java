package com.qmdm.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@ControllerAdvice
public class GlobalExceptionHandler {

    /**
     * {@link ResponseStatusException} несёт собственный HTTP-статус (404 «не найдено»,
     * 409 «конфликт», 400 «невалидные данные», …) — его и надо вернуть.
     *
     * <p>Обработчик обязателен: без него исключение перехватывалось бы
     * {@link #handleRuntimeException(RuntimeException)} (ResponseStatusException —
     * наследник RuntimeException) и любой ответ превращался в 400, что противоречит
     * требованиям к кодам ответов (`.clinerules/02-server-backend.md` §3.3).
     *
     * <p>Контур устройств имеет собственный локальный обработчик
     * ({@code HmdmPublicApiController#handleEnrollmentError}) — он специфичнее и
     * продолжает работать как прежде.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleResponseStatus(ResponseStatusException ex) {
        Map<String, String> response = new HashMap<>();
        String message = ex.getReason();
        response.put("message", (message != null && !message.isBlank())
                ? message
                : "Ошибка обработки запроса");
        response.put("status", "error");
        return ResponseEntity.status(ex.getStatusCode()).body(response);
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, String>> handleRuntimeException(RuntimeException ex) {
        Map<String, String> response = new HashMap<>();
        response.put("message", ex.getMessage());
        response.put("status", "error");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    /**
     * Ошибки Bean Validation (@Valid): возвращаем 400 с перечнем полей
     * (без стектрейсов и внутренних деталей).
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidationException(MethodArgumentNotValidException ex) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(this::describeFieldError)
                .collect(Collectors.joining("; "));
        Map<String, String> response = new HashMap<>();
        response.put("message", details.isEmpty() ? "Некорректные данные запроса" : details);
        response.put("status", "error");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    private String describeFieldError(FieldError error) {
        String message = error.getDefaultMessage();
        return (message != null && !message.isBlank())
                ? message
                : error.getField() + ": некорректное значение";
    }
}
