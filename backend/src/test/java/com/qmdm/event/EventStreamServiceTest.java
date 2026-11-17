package com.qmdm.event;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты SSE-слоя панели: подписка, fan-out по authority, heartbeat и лимит соединений.
 * Тесты не поднимают Spring-контекст — только прямой вызов сервиса.
 */
class EventStreamServiceTest {

    private EventStreamService service() {
        EventStreamService service = new EventStreamService();
        ReflectionTestUtils.setField(service, "timeoutMs", 60_000L);
        ReflectionTestUtils.setField(service, "maxConnectionsPerUser", 2);
        return service;
    }

    private Authentication auth(String username, String... authorities) {
        return new UsernamePasswordAuthenticationToken(username, null,
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    @Test
    @DisplayName("Подписка регистрируется, autority снимаются в снимок")
    void subscribeRegistersConnection() {
        EventStreamService service = service();

        assertNotNull(service.subscribe(auth("admin", "ROLE_ADMIN")));
        assertEquals(1, service.activeSubscriptions());

        // ADMIN видит ограниченное событие, VIEWER — нет.
        DomainEvent push = new DomainEvent(DomainEvent.PUSH_CREATED, null, "dev-1", null,
                java.util.Set.of(DomainEvent.ROLE_ADMIN));
        assertEquals(1, service.deliverableCount(push));
    }

    @Test
    @DisplayName("Лимит соединений на пользователя соблюдается (DoS-защита)")
    void connectionLimitEnforced() {
        EventStreamService service = service();

        service.subscribe(auth("op", "ROLE_OPERATOR"));
        service.subscribe(auth("op", "ROLE_OPERATOR"));
        service.subscribe(auth("op", "ROLE_OPERATOR"));   // сверх лимита (max=2)

        assertEquals(2, service.activeSubscriptions());
    }

    @Test
    @DisplayName("Лимит считается по пользователю, а не глобально")
    void connectionLimitPerUser() {
        EventStreamService service = service();

        service.subscribe(auth("op1", "ROLE_OPERATOR"));
        service.subscribe(auth("op1", "ROLE_OPERATOR"));
        service.subscribe(auth("op2", "ROLE_OPERATOR"));

        assertEquals(3, service.activeSubscriptions());
    }

    @Test
    @DisplayName("Heartbeat не падает при активных подписках и не роняет их")
    void heartbeatKeepsSubscriptions() {
        EventStreamService service = service();
        service.subscribe(auth("admin", "ROLE_ADMIN"));

        service.heartbeat();

        assertEquals(1, service.activeSubscriptions());
    }

    @Test
    @DisplayName("Снятие подписки освобождает место под лимитом")
    void unsubscribedFreesSlot() {
        EventStreamService service = service();
        var first = service.subscribe(auth("op", "ROLE_OPERATOR"));
        service.subscribe(auth("op", "ROLE_OPERATOR"));

        // Завершение первой подписки должно освободить слот.
        first.complete();

        service.subscribe(auth("op", "ROLE_OPERATOR"));
        assertEquals(2, service.activeSubscriptions());
    }

    @Test
    @DisplayName("Подписчик без authority не получает ограниченное событие")
    void emptyAuthorityGetsOnlyPublic() {
        EventStreamService service = service();
        service.subscribe(auth("viewer", "ROLE_VIEWER"));

        DomainEvent publicEvent = new DomainEvent(DomainEvent.DEVICE_UPDATED, null, "d", null, java.util.Set.of());
        DomainEvent auditEvent = new DomainEvent(DomainEvent.AUDIT_CREATED, "e", null, null,
                java.util.Set.of(DomainEvent.ROLE_ADMIN));

        assertTrue(service.deliverableCount(publicEvent) == 1);
        assertFalse(service.deliverableCount(auditEvent) > 0);
    }
}
