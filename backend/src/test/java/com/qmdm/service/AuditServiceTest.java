package com.qmdm.service;

import com.qmdm.dto.audit.AuditLogDto;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.AuditLog;
import com.qmdm.model.User;
import com.qmdm.repository.AuditLogRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты журнала аудита ({@link AuditService}).
 *
 * <p>Ключевые инварианты: сбой записи аудита <b>не роняет</b> бизнес-операцию
 * ({@code REQUIRES_NEW} + {@code try/catch}), лимиты выборки применяются жёстко
 * (защита от выгрузки всей таблицы), а секреты в {@code details} не попадают —
 * см. {@code 04-security-mdm.md} §7.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuditServiceTest {

    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private DomainEventPublisher eventPublisher;

    @InjectMocks
    private AuditService service;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    /** Аутентификация контекста от имени учётной записи панели. */
    private void authenticateAs(User user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    private static User user(String id, String username) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        return u;
    }

    @SuppressWarnings("unchecked")
    private void stubEmptyPage() {
        when(auditLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
    }

    // ================= record() =================

    @Test
    @DisplayName("Запись аудита сохраняет действие, сущность и контекст, публикует событие")
    void recordsEntryAndPublishesEvent() {
        var captor = ArgumentCaptor.forClass(AuditLog.class);

        service.record(AuditService.ACTION_DELETE, AuditService.ENTITY_DEVICE, "dev-1",
                Map.of("name", "Склад №1"));

        verify(auditLogRepository).save(captor.capture());
        AuditLog saved = captor.getValue();
        assertEquals(AuditService.ACTION_DELETE, saved.getAction());
        assertEquals(AuditService.ENTITY_DEVICE, saved.getEntityType());
        assertEquals("dev-1", saved.getEntityId());
        assertEquals("Склад №1", saved.getDetails().get("name"));
        verify(eventPublisher).auditCreated(AuditService.ENTITY_DEVICE, "dev-1");
    }

    @Test
    @DisplayName("Логин и ID пользователя берутся из SecurityContext")
    void takesUsernameAndUserIdFromContext() {
        authenticateAs(user("user-42", "admin"));
        var captor = ArgumentCaptor.forClass(AuditLog.class);

        service.record(AuditService.ACTION_CREATE, AuditService.ENTITY_SETTING, "map.tiles.url", null);

        verify(auditLogRepository).save(captor.capture());
        assertEquals("admin", captor.getValue().getUsername());
        assertEquals("user-42", captor.getValue().getUserId());
    }

    @Test
    @DisplayName("Анонимный вызов сохраняет запись без логина и ID")
    void anonymousHasNoUsername() {
        var captor = ArgumentCaptor.forClass(AuditLog.class);

        service.record(AuditService.ACTION_EXPORT, AuditService.ENTITY_REPORT, "inventory", null);

        verify(auditLogRepository).save(captor.capture());
        assertNull(captor.getValue().getUsername());
        assertNull(captor.getValue().getUserId());
    }

    @Test
    @DisplayName("IP берётся из X-Forwarded-For (первый адрес цепочки)")
    void takesIpFromForwardedFor() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Forwarded-For", "203.0.113.9, 10.0.0.1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        var captor = ArgumentCaptor.forClass(AuditLog.class);

        service.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_DEVICE, "dev-2", null);

        verify(auditLogRepository).save(captor.capture());
        assertEquals("203.0.113.9", captor.getValue().getIpAddress());
    }

    @Test
    @DisplayName("Без X-Forwarded-For используется remoteAddr; вне HTTP-контекста — null")
    void fallsBackToRemoteAddrThenNull() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.79.1.50");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        var captor = ArgumentCaptor.forClass(AuditLog.class);

        service.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_DEVICE, "dev-3", null);
        verify(auditLogRepository).save(captor.capture());
        assertEquals("10.79.1.50", captor.getValue().getIpAddress());

        RequestContextHolder.resetRequestAttributes();
        service.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_DEVICE, "dev-3", null);
        verify(auditLogRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        assertNull(captor.getValue().getIpAddress());
    }

    @Test
    @DisplayName("Сбой сохранения аудита НЕ пробрасывается наружу и не публикует событие")
    void failureIsSwallowed() {
        when(auditLogRepository.save(any(AuditLog.class))).thenThrow(new RuntimeException("db down"));

        assertDoesNotThrow(() -> service.record(AuditService.ACTION_DELETE,
                AuditService.ENTITY_DEVICE_LOG, "dev-4", Map.of("deleted", 10)));
        verify(eventPublisher, never()).auditCreated(any(), any());
    }

    // ================= search() / export() =================

    @Test
    @DisplayName("search: page<0 → 0, size>500 → 500, сортировка createdAt DESC")
    void searchClampsPaging() {
        stubEmptyPage();
        var pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

        Page<AuditLogDto> page = service.search(null, null, null, null, null, null, -5, 9999);

        verify(auditLogRepository).findAll(any(Specification.class), pageableCaptor.capture());
        Pageable p = pageableCaptor.getValue();
        assertEquals(0, p.getPageNumber());
        assertEquals(500, p.getPageSize());
        assertEquals(Sort.Direction.DESC, p.getSort().getOrderFor("createdAt").getDirection());
        assertNotNull(page);
    }

    @Test
    @DisplayName("search: size<1 → 1 (нулевая страница невозможна)")
    void searchFloorsSize() {
        stubEmptyPage();
        var pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

        service.search(null, null, null, null, null, null, 0, 0);

        verify(auditLogRepository).findAll(any(Specification.class), pageableCaptor.capture());
        assertEquals(1, pageableCaptor.getValue().getPageSize());
    }

    @Test
    @DisplayName("export: лимит жёстко ограничен 10 000 строками")
    void exportCapsLimit() {
        stubEmptyPage();
        var pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

        service.export(LocalDateTime.now().minusDays(1), LocalDateTime.now(), 1_000_000);

        verify(auditLogRepository).findAll(any(Specification.class), pageableCaptor.capture());
        Pageable p = pageableCaptor.getValue();
        assertEquals(0, p.getPageNumber());
        assertEquals(10000, p.getPageSize());
        assertTrue(p.getSort().isSorted());
    }
}
