package com.qmdm.controller;

import com.qmdm.dto.remote.RemoteSessionDto;
import com.qmdm.dto.remote.RemoteSessionRequest;
import com.qmdm.event.EventTicketService;
import com.qmdm.service.AuditService;
import com.qmdm.service.remote.RemoteSessionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Сессии удалённого управления экрана для панели (G10).
 *
 * <p><b>Права (наименьшие привилегии).</b> Запрос сессии и остановка требуют authority
 * {@code device:write}; просмотр истории — {@code device:read}. Дополнительно сервис
 * проверяет роль: <b>инъекция (управление) — только ADMIN</b>, просмотр — ADMIN/OPERATOR,
 * роль VIEWER к потоку не подключается ({@code 04-security-mdm.md} §3.1).
 *
 * <p><b>Почему это важно для кода.</b> Скрытие кнопок в UI — не защита: сервер обязан
 * отказать самому запросу. Здесь проверка идёт на обоих уровнях: аннотацией (authority)
 * и внутри сервиса (роль → право на инъекцию), потому что «OPERATOR с правом device:write»
 * вправе запросить сессию, но не вправе управлять устройством.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RemoteSessionController {

    private final RemoteSessionService remoteSessionService;
    private final AuditService auditService;
    private final EventTicketService eventTicketService;

    /**
     * Запрос сессии удалённого управления (RT1).
     *
     * <p>{@code 201 Created} — именно создание ресурса-сессии: панель получает
     * идентификатор, по которому наблюдает состояние и может остановить сессию.
     */
    @PostMapping("/devices/{deviceId}/remote-sessions")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<RemoteSessionDto> request(@PathVariable String deviceId,
                                                    @Valid @RequestBody(required = false)
                                                    RemoteSessionRequest request,
                                                    Authentication authentication) {
        boolean admin = hasRole(authentication, "ROLE_ADMIN");
        boolean operator = hasRole(authentication, "ROLE_OPERATOR");

        RemoteSessionDto session = remoteSessionService.request(
                deviceId, request, authentication.getName(), admin, operator);

        // Факт доступа к экрану устройства обязан быть в журнале: кто, какое устройство
        // и мог ли он управлять (инъекция), а не только наблюдать.
        auditService.record(AuditService.ACTION_REMOTE_SESSION, AuditService.ENTITY_DEVICE,
                deviceId,
                Map.of("sessionId", String.valueOf(session.getId()),
                        "phase", "requested",
                        "injectionAllowed", session.isInjectionAllowed()));

        return ResponseEntity.status(HttpStatus.CREATED).body(session);
    }

    /** История сессий устройства (RT2). */
    @GetMapping("/devices/{deviceId}/remote-sessions")
    @PreAuthorize("hasAuthority('device:read')")
    public List<RemoteSessionDto> list(@PathVariable String deviceId) {
        return remoteSessionService.listByDevice(deviceId);
    }

    /**
     * Остановка сессии (RT3).
     *
     * <p>Устройство получает команду и обязано снять уведомление-индикатор: остановка —
     * не «пожелание», а требование к клиенту ({@code 04-security-mdm.md} §3.1).
     */
    @DeleteMapping("/remote-sessions/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public RemoteSessionDto stop(@PathVariable Long id, Authentication authentication) {
        RemoteSessionDto session = remoteSessionService.stop(id, authentication.getName());

        auditService.record(AuditService.ACTION_REMOTE_SESSION, AuditService.ENTITY_DEVICE,
                session.getDeviceId(),
                Map.of("sessionId", String.valueOf(session.getId()),
                        "phase", "stopped"));

        return session;
    }

    /** Роль пользователя по authority-строке (роли приходят с префиксом {@code ROLE_}). */
    private static boolean hasRole(Authentication authentication, String role) {
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (role.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Одноразовый тикет на подключение к потоку сессии (RT4).
     *
     * <p><b>Зачем тикет.</b> Браузерный WebSocket не может передать заголовок
     * {@code Authorization}, а токен сессии в query — это отдельный секрет для другого конца
     * (устройства) и панель его получать не должна. Тикет — тот же механизм, что у SSE-потока
     * ({@code POST /api/events/ticket}): живёт 30 секунд, одноразовый, привязан к пользователю,
     * и его компрометация не даёт ничего, кроме возможности подключиться к одной сессии.
     *
     * <p><b>Почему тикет выдаётся здесь, а не переиспользуется SSE-тикет.</b> SSE-тикет
     * открывает поток событий панели, а здесь — изображение экрана устройства. Разные
     * области доступа <b>не должны</b> открываться одним ключом: иначе «право на события»
     * незаметно превращалось бы в «право на экран».
     *
     * <p><b>{@code sessionId} в ответе — не секрет</b> и нужен панели, чтобы собрать адрес
     * потока; тикет — единственное, что подтверждает право на подключение.
     */
    @PostMapping("/remote-sessions/{id}/ticket")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<Map<String, Object>> issueStreamTicket(@PathVariable Long id,
                                                                 Authentication authentication) {
        // Проверка роли и живости сессии выполняется сервисом: тикет не выдаётся на то,
        // к чему подключаться нельзя (иначе панель получала бы «ключ от пустой комнаты»
        // и не понимала бы, почему подключение отклонено).
        remoteSessionService.assertStreamAccessible(id, authentication.getName(),
                hasRole(authentication, "ROLE_ADMIN"),
                hasRole(authentication, "ROLE_OPERATOR"));

        EventTicketService.TicketResponse ticket = eventTicketService.issue(authentication);

        // LinkedHashMap, а не Map.of: Map.of падает на null-значении, а расширение набора
        // полей не должно превращаться в падение.
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("ticket", ticket.getTicket());
        body.put("expiresAt", ticket.getExpiresAt());
        body.put("expiresAtIso", ticket.getExpiresAtIso());
        body.put("sessionId", id);
        body.put("streamPath", com.qmdm.remote.RemoteSessionWebSocketHandler.PATH);
        return ResponseEntity.ok(body);
    }
}
