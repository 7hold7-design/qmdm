package com.qmdm.event;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Одноразовые тикеты для SSE-подписки ({@code EventSource} не умеет слать
 * заголовок {@code Authorization}).
 *
 * <p><b>Почему не передаём JWT в query напрямую:</b> URL попадает в access-логи nginx,
 * историю браузера и Referer — токен сессии там оказываться не должен
 * ({@code 04-security-mdm.md} §1.2). Тикет живёт {@code qmdm.events.ticket-ttl-ms}
 * (по умолчанию 30 с), одноразовый, и его компрометация даёт только возможность
 * открыть поток на несколько секунд.
 *
 * <p>Генерация — {@link SecureRandom} (не {@code Math.random}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EventTicketService {

    @Value("${qmdm.events.ticket-ttl-ms:30000}")
    private long ticketTtlMs;

    /** Дефолт на случай, если значение не подставлено (юнит-тесты, ранний старт контекста). */
    private static final long DEFAULT_TICKET_TTL_MS = 30_000L;

    private final SecureRandom secureRandom = new SecureRandom();

    private final Map<String, Ticket> tickets = new ConcurrentHashMap<>();

    /** Выдаёт одноразовый тикет текущему пользователю. */
    public TicketResponse issue(Authentication authentication) {
        String username = authentication != null ? authentication.getName() : null;
        if (username == null) {
            throw new IllegalStateException("Ticket requires authenticated user");
        }
        purgeExpired();

        byte[] random = new byte[32];
        secureRandom.nextBytes(random);
        String value = Base64.getUrlEncoder().withoutPadding().encodeToString(random);

        // 0 — значение не подставлено (юнит-тест/ранний контекст); отрицательное — валидный кейс «уже просрочен».
        long ttl = ticketTtlMs != 0 ? ticketTtlMs : DEFAULT_TICKET_TTL_MS;
        long expiresAt = System.currentTimeMillis() + ttl;
        tickets.put(value, new Ticket(username, expiresAt));
        return new TicketResponse(value, expiresAt);
    }

    /**
     * Проверяет и «сжигает» тикет.
     *
     * @return имя пользователя или {@code null}, если тикет неизвестен/просрочен/уже использован
     */
    public String consume(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        Ticket ticket = tickets.remove(value);
        if (ticket == null) {
            return null;
        }
        if (ticket.expiresAt < System.currentTimeMillis()) {
            log.debug("SSE ticket expired for user {}", ticket.username);
            return null;
        }
        return ticket.username;
    }

    private void purgeExpired() {
        long now = System.currentTimeMillis();
        tickets.entrySet().removeIf(e -> e.getValue().expiresAt < now);
    }

    private record Ticket(String username, long expiresAt) {
    }

    /** Ответ на выдачу тикета: значение и момент истечения (epoch ms). */
    @Data
    public static class TicketResponse {
        private final String ticket;
        private final long expiresAt;

        public TicketResponse(String ticket, long expiresAt) {
            this.ticket = ticket;
            this.expiresAt = expiresAt;
        }

        /** Момент истечения в ISO-8601 (для отладки на клиенте). */
        public String getExpiresAtIso() {
            return Instant.ofEpochMilli(expiresAt).toString();
        }
    }
}
