package com.qmdm.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Мост «доменное событие → SSE-поток панели».
 *
 * <p>Server-Sent Events (SSE) — односторонний push по обычному HTTPS: проходит через
 * существующий nginx, не требует новых зависимостей ({@code SseEmitter} из spring-web)
 * и дешёво удерживает соединения благодаря включённым виртуальным потокам Tomcat.
 *
 * <p><b>Безопасность</b> (см. {@code 04-security-mdm.md}):
 * <ul>
 *   <li>fan-out фильтруется по authority подписчика ({@link DomainEvent#visibleTo}) —
 *       VIEWER не получает события push/аудит;</li>
 *   <li>лимит одновременных соединений на пользователя (DoS-защита);</li>
 *   <li>соединение само закрывается по таймауту и при ошибке записи (нет утечки emitter'ов);</li>
 *   <li>heartbeat — чтобы прокси/TLS не разорвали простаивающее соединение.</li>
 * </ul>
 */
@Slf4j
@Service
public class EventStreamService {

    /** Таймаут SSE-соединения (мс). После — соединение закрывается, фронт переподключается. */
    @Value("${qmdm.events.timeout-ms:1800000}")
    private long timeoutMs;

    /** Максимум одновременных SSE-соединений одного пользователя. */
    @Value("${qmdm.events.max-connections-per-user:5}")
    private int maxConnectionsPerUser;

    /** Активные подписки. */
    private final CopyOnWriteArrayList<Subscription> subscriptions = new CopyOnWriteArrayList<>();

    /** Пользователь → число активных соединений. */
    private final Map<String, Integer> connectionsPerUser = new ConcurrentHashMap<>();

    private final AtomicLong sequence = new AtomicLong();

    /** Подписка: emitter + снимок authority пользователя на момент подключения. */
    private record Subscription(SseEmitter emitter, String username, Set<String> authorities) {
    }

    /**
     * Регистрирует SSE-подписку аутентифицированного пользователя.
     *
     * @param authentication аутентификация из SecurityContext
     * @return emitter, который Spring держит открытым до таймаута/completion
     */
    public SseEmitter subscribe(Authentication authentication) {
        String username = authentication != null && authentication.getName() != null
                ? authentication.getName() : "anonymous";
        Set<String> authorities = authentication == null
                ? Set.of()
                : authentication.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .collect(Collectors.toUnmodifiableSet());

        // Лимит соединений: считаем суммарно по пользователю (утечка emitter'ов = DoS).
        int current = connectionsPerUser.merge(username, 1, Integer::sum);
        if (current > maxConnectionsPerUser) {
            connectionsPerUser.computeIfPresent(username, (k, v) -> v > 1 ? v - 1 : null);
            log.warn("SSE connection limit exceeded for user {}: {} (max {})",
                    username, current, maxConnectionsPerUser);
            SseEmitter rejected = new SseEmitter(0L);
            rejected.completeWithError(new IllegalStateException("Too many event stream connections"));
            return rejected;
        }

        SseEmitter emitter = new SseEmitter(timeoutMs);
        Subscription sub = new Subscription(emitter, username, authorities);
        subscriptions.add(sub);

        Runnable cleanup = () -> remove(sub);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());

        // Первое событие — подтверждение подписки (фронт по нему включает «live»-индикатор).
        send(sub, "ready", Map.of("user", username, "serverTime", System.currentTimeMillis()));
        log.info("SSE subscribed: user={} (active subscriptions={})", username, subscriptions.size());
        return emitter;
    }

    /** Fan-out доменного события всем подписчикам, которым оно разрешено. */
    @EventListener
    public void onDomainEvent(DomainEvent event) {
        if (subscriptions.isEmpty()) {
            return;
        }
        Map<String, Object> payload = toPayload(event);
        int delivered = 0;
        for (Subscription sub : subscriptions) {
            if (!event.visibleTo(sub.authorities)) {
                continue;
            }
            if (send(sub, "domain-event", payload)) {
                delivered++;
            }
        }
        if (delivered > 0) {
            log.debug("SSE fan-out: type={} delivered={}", event.type(), delivered);
        }
    }

    /**
     * Heartbeat: комментарий (не событие) каждые {@code qmdm.events.heartbeat-ms}.
     * Держит соединение живым через прокси и позволяет заметить «мёртвые» emitter'ы.
     */
    @Scheduled(fixedRateString = "${qmdm.events.heartbeat-ms:25000}")
    public void heartbeat() {
        if (subscriptions.isEmpty()) {
            return;
        }
        for (Subscription sub : subscriptions) {
            try {
                sub.emitter.send(SseEmitter.event().comment("hb"));
            } catch (Exception e) {
                remove(sub);
            }
        }
    }

    /** Текущее число активных подписок (для диагностики/тестов). */
    public int activeSubscriptions() {
        return subscriptions.size();
    }

    /** Скольким активным подписчикам разрешено видеть событие (для диагностики/тестов). */
    public int deliverableCount(DomainEvent event) {
        return (int) subscriptions.stream().filter(s -> event.visibleTo(s.authorities)).count();
    }

    private Map<String, Object> toPayload(DomainEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", sequence.incrementAndGet());
        payload.put("type", event.type());
        if (event.entityId() != null) {
            payload.put("entityId", event.entityId());
        }
        if (event.deviceId() != null) {
            payload.put("deviceId", event.deviceId());
        }
        if (!event.meta().isEmpty()) {
            payload.put("meta", event.meta());
        }
        payload.put("ts", System.currentTimeMillis());
        return payload;
    }

    /** Запись в конкретный emitter; при ошибке подписка снимается. */
    private boolean send(Subscription sub, String eventName, Object data) {
        try {
            sub.emitter.send(SseEmitter.event().name(eventName).data(data));
            return true;
        } catch (IOException | IllegalStateException e) {
            // Клиент отвалился — тихо снимаем подписку.
            remove(sub);
            return false;
        } catch (Exception e) {
            remove(sub);
            log.debug("SSE send failed for user {}: {}", sub.username, e.getMessage());
            return false;
        }
    }

    private void remove(Subscription sub) {
        if (!subscriptions.remove(sub)) {
            return;
        }
        connectionsPerUser.computeIfPresent(sub.username, (k, v) -> v > 1 ? v - 1 : null);
        log.debug("SSE unsubscribed: user={} (active subscriptions={})", sub.username, subscriptions.size());
    }
}
