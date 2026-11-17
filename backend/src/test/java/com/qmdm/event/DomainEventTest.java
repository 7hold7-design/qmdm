package com.qmdm.event;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты модели доменного события панели: событие — «сигнал» (тип + id) без секретов,
 * видимость фильтруется по authority подписчика ({@code 04-security-mdm.md} §6.3).
 */
class DomainEventTest {

    @Test
    @DisplayName("Событие без requiredRoles видно любому подписчику")
    void publicEventVisibleToAll() {
        DomainEvent event = new DomainEvent(DomainEvent.DEVICE_UPDATED, null, "dev-1", null, Set.of());

        assertTrue(event.visibleTo(Set.of("ROLE_VIEWER")));
        assertTrue(event.visibleTo(Set.of("ROLE_ADMIN", "device:read")));
        assertTrue(event.visibleTo(Set.of()));
    }

    @Test
    @DisplayName("Ограниченное событие видно только ADMIN/OPERATOR")
    void restrictedEventVisibleOnlyToAllowedRoles() {
        DomainEvent push = new DomainEvent(DomainEvent.PUSH_CREATED, null, "dev-1", null,
                Set.of(DomainEvent.ROLE_ADMIN, DomainEvent.ROLE_OPERATOR));

        assertTrue(push.visibleTo(Set.of("ROLE_ADMIN")));
        assertTrue(push.visibleTo(Set.of("ROLE_OPERATOR", "device:write")));
        assertFalse(push.visibleTo(Set.of("ROLE_VIEWER")));
        assertFalse(push.visibleTo(null));
    }

    @Test
    @DisplayName("Событие аудита видно только ADMIN (но, не VIEWER/OPERATOR)")
    void auditEventAdminOnly() {
        DomainEvent audit = new DomainEvent(DomainEvent.AUDIT_CREATED, "entity-1", null, null,
                Set.of(DomainEvent.ROLE_ADMIN));

        assertTrue(audit.visibleTo(Set.of("ROLE_ADMIN")));
        assertFalse(audit.visibleTo(Set.of("ROLE_OPERATOR")));
        assertFalse(audit.visibleTo(Set.of("ROLE_VIEWER")));
    }

    @Test
    @DisplayName("null meta/roles нормализуются в пустые неизменяемые коллекции")
    void nullCollectionsNormalized() {
        DomainEvent event = new DomainEvent(DomainEvent.LOG_CREATED, null, "dev-1", null, null);

        assertTrue(event.meta().isEmpty());
        assertTrue(event.requiredRoles().isEmpty());
        // Неизменяемость — часть контракта: событие нельзя «дописать» после публикации.
        assertThrows(UnsupportedOperationException.class, () -> event.meta().put("x", "y"));
    }

    @Test
    @DisplayName("meta не мутируется после создания (защита от утечки данных в поток)")
    void metaIsImmutableCopy() {
        DomainEvent event = new DomainEvent(DomainEvent.LOCATION_CREATED, null, "dev-1",
                java.util.Map.of("saved", 3), Set.of());

        assertEquals(3, event.meta().get("saved"));
        assertEquals(1, event.meta().size());
    }
}
