package com.qmdm.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;

/**
 * HTTP Basic-аутентификация эндпоинта метрик Prometheus (G7).
 *
 * <p><b>Зачем отдельный фильтр, а не {@code http.httpBasic()}.</b> Штатный httpBasic берёт
 * {@code AuthenticationProvider} из общего {@code AuthenticationManager}, а он обслуживает и
 * вход в панель ({@code AuthController}). Учётная запись мониторинга в общем менеджере дала бы
 * возможность получить JWT панели — то есть превратила бы техническую учётку в учётку
 * администратора. Здесь проверка полностью локальна для эндпоинта метрик и в общий менеджер не
 * попадает ({@code 04-security-mdm.md} §6.3 — наименьшие привилегии).
 *
 * <p><b>Что защищаем.</b> Метрики раскрывают внутреннее устройство контура (число устройств,
 * объёмы телеметрии, стек вызовов) — наружу их публиковать нельзя ({@code 04-security-mdm.md}
 * §7). nginx {@code /actuator/**} не проксирует, а на самом эндпоинте стоит Basic-проверка с
 * учётными данными <b>только из окружения</b>.
 *
 * <p><b>Fail-closed.</b> Если логин/пароль не заданы, эндпоинт <b>закрыт полностью</b> (401) —
 * отсутствие настройки не должно означать «открыто всем».
 *
 * <p><b>Constant-time.</b> Логин и пароль сравниваются через
 * {@link MessageDigest#isEqual(byte[], byte[])} (не {@code String.equals}), чтобы исключить
 * timing-атаку посимвольного подбора ({@code 04-security-mdm.md} §5.4).
 */
@Slf4j
public class MetricsAccessFilter extends OncePerRequestFilter {

    /** Путь эндпоинта метрик Prometheus (без base-path). */
    public static final String METRICS_PATH = "/actuator/prometheus";

    /** Роль, которой достаточно для чтения метрик (техническая, не роль панели). */
    public static final String ROLE = "MONITORING";

    private static final String BASIC_PREFIX = "Basic ";

    private final byte[] expectedUsername;
    private final byte[] expectedPassword;

    /**
     * @param username логин из конфигурации (не секрет); пусто — доступ закрыт
     * @param password пароль из окружения; пусто — доступ закрыт
     */
    public MetricsAccessFilter(String username, String password) {
        this.expectedUsername = toBytes(username);
        this.expectedPassword = toBytes(password);
    }

    /** Учётные данные заданы? Если нет — фильтр ничего не пропускает (fail-closed). */
    public boolean isConfigured() {
        return expectedUsername.length > 0 && expectedPassword.length > 0;
    }

    private static byte[] toBytes(String value) {
        return value == null ? new byte[0] : value.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        // Фильтр добавлен только в цепочку метрик, но проверка пути — страховка от
        // случайного подключения к основной цепочке: чужой запрос не должен «падать» в 401.
        return !METRICS_PATH.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain)
            throws ServletException, IOException {

        if (!isConfigured()) {
            // Не настроено = закрыто. WARN помогает эксплуатации понять, почему Prometheus
            // получает 401, а не «молча ничего не видит».
            log.warn("Metrics endpoint {} is CLOSED: qmdm.metrics.username/password not configured", METRICS_PATH);
            unauthorized(response, "Metrics access not configured");
            return;
        }

        String[] credentials = parseBasic(request.getHeader("Authorization"));
        if (credentials == null) {
            unauthorized(response, "Basic authentication required");
            return;
        }

        // Оба сравнения вычисляются всегда (&, а не &&) — чтобы неудача по логину не
        // сокращала время ответа и не выдавала, «что именно не совпало».
        boolean userOk = MessageDigest.isEqual(expectedUsername,
                credentials[0].getBytes(StandardCharsets.UTF_8));
        boolean passOk = MessageDigest.isEqual(expectedPassword,
                credentials[1].getBytes(StandardCharsets.UTF_8));
        if (!(userOk & passOk)) {
            log.warn("Metrics access denied: {} {} (bad credentials)", request.getMethod(), METRICS_PATH);
            unauthorized(response, "Invalid metrics credentials");
            return;
        }

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        credentials[0], null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + ROLE))));
        filterChain.doFilter(request, response);
    }

    /** Разбирает заголовок {@code Authorization: Basic <base64(user:pass)>}. */
    private static String[] parseBasic(String header) {
        if (header == null || !header.startsWith(BASIC_PREFIX)) {
            return null;
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(header.substring(BASIC_PREFIX.length()).trim());
            String pair = new String(decoded, StandardCharsets.UTF_8);
            int sep = pair.indexOf(':');
            if (sep < 0) {
                return null;
            }
            return new String[]{ pair.substring(0, sep), pair.substring(sep + 1) };
        } catch (IllegalArgumentException ex) {
            // Не-base64 заголовок — трактуем как отсутствие учётных данных.
            return null;
        }
    }

    private static void unauthorized(HttpServletResponse response, String reason) throws IOException {
        response.setHeader("WWW-Authenticate", "Basic realm=\"qmdm-metrics\"");
        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, reason);
    }
}
