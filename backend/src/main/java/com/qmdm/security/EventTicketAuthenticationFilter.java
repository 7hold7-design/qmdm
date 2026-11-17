package com.qmdm.security;

import com.qmdm.event.EventTicketService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Аутентификация SSE-потока панели по одноразовому тикету.
 *
 * <p>Браузерный {@code EventSource} не может передать заголовок {@code Authorization},
 * поэтому фронт сначала получает тикет обычным {@code POST /api/events/ticket} (с JWT),
 * а затем подключается как {@code GET /api/events/stream?ticket=...}. Этот фильтр
 * «сжигает» тикет (одноразовость) и устанавливает тот же {@code Authentication},
 * что и {@link JwtAuthenticationFilter}, — дальше работают штатные правила
 * безопасности и {@code EventStreamService} (фильтрация событий по authority).
 *
 * <p>Работает только для пути {@code /api/events/stream}; остальные запросы
 * делегируются дальше без изменений. Заголовок {@code Authorization} также
 * поддерживается (для не-браузерных клиентов и {@code fetch}-стрима).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventTicketAuthenticationFilter extends OncePerRequestFilter {

    /** Путь SSE-потока (единственная точка, где применяется тикет). */
    private static final String STREAM_PATH = "/api/events/stream";
    private static final String TICKET_PARAM = "ticket";

    private final EventTicketService eventTicketService;
    private final UserDetailsService userDetailsService;

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        // Фильтр нужен только для потока без Authorization (тикет в query).
        return !STREAM_PATH.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain)
            throws ServletException, IOException {

        // Если JWT уже пришёл заголовком — тикет не нужен (обрабатывает JwtAuthenticationFilter).
        if (SecurityContextHolder.getContext().getAuthentication() == null
                && request.getHeader("Authorization") == null) {
            String ticket = request.getParameter(TICKET_PARAM);
            String username = eventTicketService.consume(ticket);
            if (username != null) {
                try {
                    UserDetails userDetails = userDetailsService.loadUserByUsername(username);
                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            userDetails, null, userDetails.getAuthorities());
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                    log.debug("SSE stream authenticated by ticket for user {}", username);
                } catch (Exception e) {
                    // Пользователь удалён/заблокирован — тикет уже сожжён, доступа нет.
                    log.warn("SSE ticket accepted but user {} cannot be loaded: {}", username, e.getMessage());
                }
            } else if (ticket != null) {
                log.debug("SSE ticket rejected (unknown, expired or already used)");
            }
        }

        filterChain.doFilter(request, response);
    }
}
