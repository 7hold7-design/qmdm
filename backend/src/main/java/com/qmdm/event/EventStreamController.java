package com.qmdm.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE-поток событий для веб-панели: {@code GET /api/events/stream}.
 *
 * <p>Панель вместо {@code refetchInterval} (polling каждые 10–15 с) держит одно соединение
 * и получает «сигналы» об изменениях, после чего инвалидирует нужные React-Query ключи.
 *
 * <p><b>Авторизация.</b> Поток закрыт JWT (как весь {@code /api/**}); {@code EventSource}
 * не умеет передавать заголовок {@code Authorization}, поэтому фронт получает
 * короткоживущий одноразовый тикет ({@code POST /api/events/ticket}) и передаёт его
 * в query-параметре. Основной JWT в URL не попадает (иначе он оседал бы в логах nginx).
 *
 * <p>Формат события (SSE): {@code event: domain-event}, {@code data: {"type",...}}.
 */
@Slf4j
@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventStreamController {

    private final EventStreamService eventStreamService;
    private final EventTicketService eventTicketService;

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'VIEWER')")
    public SseEmitter stream(Authentication authentication) {
        log.info("SSE stream requested by user={}", authentication != null ? authentication.getName() : "?");
        return eventStreamService.subscribe(authentication);
    }

    /** Одноразовый тикет для {@code EventSource} (см. javadoc класса). */
    @org.springframework.web.bind.annotation.PostMapping("/ticket")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'VIEWER')")
    public EventTicketService.TicketResponse ticket(Authentication authentication) {
        return eventTicketService.issue(authentication);
    }
}
