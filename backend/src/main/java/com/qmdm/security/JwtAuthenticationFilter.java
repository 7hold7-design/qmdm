package com.qmdm.security;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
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
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Аутентификация панели по JWT из заголовка {@code Authorization}.
 *
 * <p><b>Просроченный/невалидный токен не бросает исключение.</b> Ранее
 * {@code extractUsername(...)} вызывался без обработки: {@link ExpiredJwtException} пробрасывалось
 * через цепочку фильтров в {@code ERROR}-dispatch на {@code /error}, и клиент получал <b>500</b>
 * вместо <b>401</b>. Теперь причина истечения/невалидности записывается в атрибут запроса
 * ({@link #ATTR_REASON}), запрос проходит дальше <b>анонимным</b>, а корректный ответ
 * {@code 401} формирует {@link JsonAuthenticationEntryPoint} (см. {@code SecurityConfig}).
 *
 * <p>Токен и его содержимое никогда не логируются ({@code 04-security-mdm.md} §1.2).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** Атрибут запроса с причиной отказа: отличие «истёк» от «невалиден» для точки входа. */
    public static final String ATTR_REASON = "qmdm.auth.reason";

    /** Причина: срок действия токена истёк (пользователь должен перелогиниться). */
    public static final String REASON_EXPIRED = "expired";

    /** Причина: подпись/структура токена некорректны. */
    public static final String REASON_INVALID = "invalid";

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(
        @NonNull HttpServletRequest request,
        @NonNull HttpServletResponse response,
        @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        // Пропускаем запросы без заголовка Authorization
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            log.debug("No JWT token found in request, continuing filter chain");
            filterChain.doFilter(request, response);
            return;
        }

        final String jwt = authHeader.substring(7);
        final String username;

        // Разбор токена — под try/catch: исключение не должно доходить до /error (был 500).
        try {
            username = jwtService.extractUsername(jwt);
        } catch (ExpiredJwtException e) {
            request.setAttribute(ATTR_REASON, REASON_EXPIRED);
            log.debug("Expired JWT token in request {} {}", request.getMethod(), request.getRequestURI());
            filterChain.doFilter(request, response);
            return;
        } catch (JwtException | IllegalArgumentException e) {
            request.setAttribute(ATTR_REASON, REASON_INVALID);
            log.debug("Invalid JWT token in request {} {}", request.getMethod(), request.getRequestURI());
            filterChain.doFilter(request, response);
            return;
        }

        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

                if (jwtService.isTokenValid(jwt, userDetails)) {
                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities()
                    );
                    authToken.setDetails(
                        new WebAuthenticationDetailsSource().buildDetails(request)
                    );
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                    log.debug("Authenticated user: {}", username);
                } else {
                    // Подпись совпала, но срок проверить не удалось (isTokenValid сам парсит токен).
                    request.setAttribute(ATTR_REASON, REASON_EXPIRED);
                    log.debug("Invalid or expired JWT token for user: {}", username);
                }
            } catch (ExpiredJwtException e) {
                request.setAttribute(ATTR_REASON, REASON_EXPIRED);
                log.debug("Expired JWT token for user: {}", username);
            } catch (JwtException | IllegalArgumentException e) {
                request.setAttribute(ATTR_REASON, REASON_INVALID);
                log.debug("Invalid JWT token for user: {}", username);
            } catch (Exception e) {
                // Пользователь удалён/заблокирован — токен формально валиден, но доступа нет.
                request.setAttribute(ATTR_REASON, REASON_INVALID);
                log.debug("JWT user lookup failed: {}", e.getMessage());
            }
        }
        filterChain.doFilter(request, response);
    }
}
