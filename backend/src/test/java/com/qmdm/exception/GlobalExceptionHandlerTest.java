package com.qmdm.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Тесты кодов ответов {@link GlobalExceptionHandler}.
 *
 * <p>Регрессия: {@code ResponseStatusException} — наследник {@code RuntimeException},
 * поэтому без отдельного обработчика любой статус (404/409/403) превращался в 400.
 * Это ломало контракт API (`.clinerules/02-server-backend.md` §3.3,
 * `.clinerules/03-api-contracts.md`).
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("ResponseStatusException(404) -> 404 с причиной в message")
    void notFound_returns404() {
        ResponseEntity<Map<String, String>> res = handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Пользователь не найден"));

        assertEquals(404, res.getStatusCode().value());
        assertNotNull(res.getBody());
        assertEquals("Пользователь не найден", res.getBody().get("message"));
        assertEquals("error", res.getBody().get("status"));
    }

    @Test
    @DisplayName("ResponseStatusException(409) -> 409 (конфликт, не 400)")
    void conflict_returns409() {
        ResponseEntity<Map<String, String>> res = handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.CONFLICT, "Пользователь с таким именем уже существует"));

        assertEquals(409, res.getStatusCode().value());
        assertEquals("Пользователь с таким именем уже существует", res.getBody().get("message"));
    }

    @Test
    @DisplayName("ResponseStatusException(400/403) сохраняют свой код")
    void badRequestAndForbidden_keepStatus() {
        assertEquals(400, handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Отказ")).getStatusCode().value());
        assertEquals(403, handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Запрещено")).getStatusCode().value());
    }

    @Test
    @DisplayName("ResponseStatusException без reason -> понятный текст, а не null")
    void missingReason_usesFallback() {
        ResponseEntity<Map<String, String>> res = handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.NOT_FOUND));

        assertEquals(404, res.getStatusCode().value());
        assertNotNull(res.getBody().get("message"));
        assertEquals("Ошибка обработки запроса", res.getBody().get("message"));
    }

    @Test
    @DisplayName("Прочие RuntimeException остаются 400 (обратная совместимость)")
    void plainRuntimeException_stays400() {
        ResponseEntity<Map<String, String>> res = handler.handleRuntimeException(
                new IllegalStateException("Что-то пошло не так"));

        assertEquals(400, res.getStatusCode().value());
        assertEquals("Что-то пошло не так", res.getBody().get("message"));
    }

    @Test
    @DisplayName("AccessDeniedException из @PreAuthorize -> 403 (а не 400 через RuntimeException)")
    void accessDenied_returns403() {
        // Инцидент 2026-12-11: на путях permitAll (@PreAuthorize в /api/auth/**) отказ
        // в доступе перехватывался общим обработчиком RuntimeException и отдавал 400.
        ResponseEntity<Map<String, String>> res = handler.handleAccessDenied(
                new org.springframework.security.access.AccessDeniedException("Access Denied"));

        assertEquals(403, res.getStatusCode().value());
        assertNotNull(res.getBody());
        assertEquals("error", res.getBody().get("status"));
        assertEquals("Недостаточно прав для выполнения операции", res.getBody().get("message"));
    }
}
