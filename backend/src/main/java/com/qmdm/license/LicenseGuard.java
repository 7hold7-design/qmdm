package com.qmdm.license;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Фильтр применения лицензии (режим {@code hard}): при блокирующем состоянии лицензии
 * пропускает только разрешённые операции (см. {@link LicenseOperationPolicy}).
 *
 * <p><b>Решение владельца.</b> При недействительной/истёкшей лицензии панель работает
 * <b>только на чтение</b>, единственная разрешённая команда устройству — <i>factory reset</i>
 * (её отсечение до нужного типа выполняет {@code DeviceService.sendCommand}). Всё остальное
 * возвращает {@code 403} с понятным телом (без внутренних деталей).
 *
 * <p>Фильтр не дублирует проверки доступа: он лишь сужает поверхность до read-only, а роли и
 * authority, как и раньше, проверяет Spring Security.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LicenseGuard extends OncePerRequestFilter {

    private final LicenseService licenseService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        boolean blocking = licenseService.isBlocking();
        String method = request.getMethod();
        String path = request.getRequestURI();

        if (LicenseOperationPolicy.isAllowed(blocking, method, path)) {
            filterChain.doFilter(request, response);
            return;
        }

        log.warn("License blocked request: {} {}", method, path);
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(
                "{\"message\":\"Лицензия недействительна или истекла. Доступны только просмотр и сброс "
                        + "устройства к заводским настройкам.\",\"status\":\"error\"}");
    }
}
