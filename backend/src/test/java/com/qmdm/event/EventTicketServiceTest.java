package com.qmdm.event;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Тесты одноразовых тикетов для SSE: одноразовость, срок жизни, случайность значения.
 * Именно эти свойства позволяют не передавать JWT в query-параметре
 * ({@code 04-security-mdm.md} §1.2).
 */
class EventTicketServiceTest {

    private EventTicketService service;

    @BeforeEach
    void setUp() {
        service = new EventTicketService();
        ReflectionTestUtils.setField(service, "ticketTtlMs", 30_000L);
    }

    private Authentication auth(String username) {
        return new UsernamePasswordAuthenticationToken(username, null, java.util.List.of());
    }

    @Test
    @DisplayName("Выданный тикет принимается один раз и возвращает имя пользователя")
    void ticketIsSingleUse() {
        String ticket = service.issue(auth("admin")).getTicket();

        assertEquals("admin", service.consume(ticket));
        assertNull(service.consume(ticket), "повторное использование тикета должно быть отклонено");
    }

    @Test
    @DisplayName("Неизвестный/пустой тикет не аутентифицирует")
    void unknownTicketRejected() {
        assertNull(service.consume("unknown-value"));
        assertNull(service.consume(null));
        assertNull(service.consume("  "));
    }

    @Test
    @DisplayName("Просроченный тикет отклоняется")
    void expiredTicketRejected() {
        ReflectionTestUtils.setField(service, "ticketTtlMs", -1_000L);
        String ticket = service.issue(auth("admin")).getTicket();

        assertNull(service.consume(ticket), "тикет с истёкшим ttl не должен приниматься");
    }

    @Test
    @DisplayName("Значения тикетов случайны и не повторяются")
    void ticketsAreRandom() {
        String first = service.issue(auth("admin")).getTicket();
        String second = service.issue(auth("admin")).getTicket();

        assertNotNull(first);
        assertNotNull(second);
        assertNotEquals(first, second);
        // 32 байта в base64url без паддинга — 43 символа.
        assertEquals(43, first.length());
    }

    @Test
    @DisplayName("В ответе есть ISO-представление срока истечения")
    void responseCarriesExpiry() {
        EventTicketService.TicketResponse response = service.issue(auth("op"));

        assertNotNull(response.getTicket());
        assertNotNull(response.getExpiresAtIso());
        org.junit.jupiter.api.Assertions.assertTrue(response.getExpiresAt() > System.currentTimeMillis());
    }
}
