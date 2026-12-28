package com.qmdm.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import com.qmdm.security.HmacSignatureFilter;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final UserDetailsService userDetailsService;
    private final JwtAuthenticationFilter jwtAuthFilter;
    private final HmacSignatureFilter hmacSignatureFilter;
    /** Фильтр офлайн-лицензии: при блокирующем состоянии оставляет только чтение и factory reset. */
    private final com.qmdm.license.LicenseGuard licenseGuard;
    private final EventTicketAuthenticationFilter eventTicketAuthFilter;
    /** Единый формат 401 (просроченный/невалидный токен) вместо 500/403 (дефект «сессия не продлевается»). */
    private final JsonAuthenticationEntryPoint jsonAuthenticationEntryPoint;
    /** Единый формат 403 (недостаточно прав) — фронт отличает его от 401 и не выкидывает из панели. */
    private final JsonAccessDeniedHandler jsonAccessDeniedHandler;

    /**
     * Разрешённые origin панели (CSV). Значения — только из конфигурации окружения,
     * чтобы не хранить внутренние адреса в коде.
     */
    @Value("${qmdm.security.cors.allowed-origins:http://localhost:3000,http://localhost:5173,http://frontend:3000}")
    private String allowedOriginsCsv;

    /** G7: логин для чтения метрик Prometheus (не секрет). Пусто — эндпоинт закрыт. */
    @Value("${qmdm.metrics.username:}")
    private String metricsUsername;

    /** G7: пароль для чтения метрик Prometheus. Только из окружения; пусто — эндпоинт закрыт. */
    @Value("${qmdm.metrics.password:}")
    private String metricsPassword;

    /**
     * Отдельная цепочка для эндпоинта метрик Prometheus (G7).
     *
     * <p><b>Почему отдельная и выше по порядку.</b> Метрики защищены HTTP Basic с технической
     * ролью {@code MONITORING}, а не JWT панели: Prometheus не умеет JWT-токен панели, а учётная
     * запись мониторинга не должна давать доступ к панели ({@code 04-security-mdm.md} §6.3).
     * Цепочка {@code @Order(1)} перехватывает <b>единственный</b> путь
     * {@code /actuator/prometheus} и не влияет на остальную защиту — все прочие запросы идут в
     * основную цепочку.
     *
     * <p><b>Fail-closed.</b> Если логин/пароль не заданы, {@link MetricsAccessFilter} отдаёт 401:
     * «не настроено» не означает «открыто».
     */
    @Bean
    @Order(1)
    public SecurityFilterChain metricsSecurityFilterChain(HttpSecurity http) throws Exception {
        MetricsAccessFilter metricsFilter = new MetricsAccessFilter(metricsUsername, metricsPassword);
        http
            .securityMatcher(MetricsAccessFilter.METRICS_PATH)
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // Роль выставляет фильтр после успешной Basic-проверки; здесь она лишь
            // подтверждает, что запрос аутентифицирован именно как мониторинг.
            .authorizeHttpRequests(auth -> auth.anyRequest().hasRole(MetricsAccessFilter.ROLE))
            .addFilterBefore(metricsFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .addFilterBefore(hmacSignatureFilter, UsernamePasswordAuthenticationFilter.class)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                // Публичные эндпоинты - НЕ ТРЕБУЮТ АВТОРИЗАЦИИ.
                //
                // ВАЖНО: публичным остаётся только то, у чего ЕСТЬ реальная реализация
                // (04-security-mdm.md §6.2 — публичная поверхность минимальна).
                // Удалены мёртвые правила (B5′): публичный путь без контроллера — это
                // открытая поверхность, которая ничего не отдаёт, но ослабляет защиту:
                //   * /api/hmdm/v1/device/register — legacy-регистрация HMDM, контроллера нет
                //     (enrollment живёт в контуре устройств: POST /rest/public/sync/configuration/{number});
                //   * /api/test/**               — контроллера нет (осталось от отладки).
                // Проверяется тестом ApiSurfaceSnapshotTest / ревизией списка контроллеров.
                .requestMatchers("/api/auth/**").permitAll()
                .requestMatchers("/rest/**").permitAll()
                .requestMatchers("/actuator/health/**").permitAll()
                // Задел под JWKS OAuth2-ресурс-сервера (qmdm.security: spring.oauth2 закомментирован
                // в application.yml). Правило сохранено осознанно: путь отдаёт 404 и не
                // раскрывает данных, а включение OAuth2-ресурс-сервера не потребует правки безопасности.
                .requestMatchers("/.well-known/**").permitAll()
                // springdoc: интерактивная документация и снимок спецификации (только чтение схемы).
                .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
                // Раздача загруженных файлов (WebConfig.addResourceHandler("/files/**")).
                .requestMatchers("/files/**").permitAll()
                // /error обязателен: без него ERROR-dispatch (response.sendError из фильтров)
                // уходит в .anyRequest().authenticated() и подменяет корректный 401 на 403.
                .requestMatchers("/error").permitAll()
              //  .requestMatchers("/api/stats/**").permitAll()
              //  .anyRequest().permitAll()  // <- ВРЕМЕННО! 

                // Эндпоинты с ограничениями по ролям
                // Удалённое управление (G10) — ВЫШЕ общих правил /api/devices/**: Spring
                // Security применяет первое совпавшее правило, а для сессий роль VIEWER
                // недопустима (просмотр живого экрана рабочего места — доступ к приватным
                // данным, 04-security-mdm.md §3.1). Право на инъекцию дополнительно сужено
                // до ADMIN внутри RemoteSessionService.
                .requestMatchers("/api/devices/*/remote-sessions/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers("/api/remote-sessions/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.GET, "/api/devices/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/devices/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.PUT, "/api/devices/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.DELETE, "/api/devices/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PATCH, "/api/devices/**").hasAnyRole("ADMIN", "OPERATOR")
                
                .requestMatchers("/api/stats/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                // Аудит действий администратора — только ADMIN (дублирует @PreAuthorize в контроллере).
                .requestMatchers("/api/audit/**").hasRole("ADMIN")
                // SSE-поток панели: все роли (VIEWER получает только «свои» события —
                // фильтрация по authority в EventStreamService).
                .requestMatchers("/api/events/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                // Отчёты: чтение — все роли; экспорт аудита дополнительно ограничен @PreAuthorize.
                // Выгрузка истории рассылок содержит тексты объявлений и цели — как и сам раздел
                // «Сообщения», только ADMIN. Правило идёт ВЫШЕ общего /api/reports/** (Spring
                // применяет первое совпавшее), иначе OPERATOR получил бы тексты выгрузкой.
                .requestMatchers(HttpMethod.GET, "/api/reports/messages").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/reports/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                // Лицензия (офлайн-модель): статус читают все роли, перечитывание файла — только ADMIN.
                .requestMatchers(HttpMethod.GET, "/api/license", "/api/license/**")
                        .hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers("/api/license", "/api/license/**").hasRole("ADMIN")
                // Настройки панели: чтение — все роли (карта видна в карточке устройства),
                // изменение — только ADMIN (дублирует @PreAuthorize в SettingsController).
                .requestMatchers(HttpMethod.GET, "/api/settings/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers("/api/settings/**").hasRole("ADMIN")
                // Геозоны и оповещения (B2): чтение — все роли (мониторинг парка),
                // изменение правил и подтверждение — OPERATOR/ADMIN (дублирует @PreAuthorize).
                .requestMatchers(HttpMethod.GET, "/api/geofences/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/geofences/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.PUT, "/api/geofences/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.DELETE, "/api/geofences/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/alerts/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers("/api/alerts/**").hasAnyRole("ADMIN", "OPERATOR")
                // Сообщения администратора (рассылка на парк/группу/устройство): текст видят
                // пользователи устройств, и он выглядит как системное уведомление MDM — это канал
                // массовой коммуникации (риск фишинга «от имени администратора»), поэтому только ADMIN.
                .requestMatchers("/api/messages", "/api/messages/**").hasRole("ADMIN")
                // Эндпоинты для конфигураций
                .requestMatchers(HttpMethod.GET, "/api/configurations/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/configurations/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.PUT, "/api/configurations/**").hasAnyRole("ADMIN", "OPERATOR")
              //  .requestMatchers(HttpMethod.PUT, "/api/configurations/**").authenticated()
                .requestMatchers(HttpMethod.DELETE, "/api/configurations/**").hasRole("ADMIN")
                
                // Профили устройств (SOTI-подобная модель): профиль приоритетнее конфигурации.
                // Чтение — все роли (администратор должен видеть, почему на устройстве именно так),
                // изменение — ADMIN/OPERATOR, удаление — ADMIN: удаление профиля разом меняет
                // настройки всех устройств, где он назначен (дублирует @PreAuthorize контроллера).
                .requestMatchers(HttpMethod.GET, "/api/profiles", "/api/profiles/**")
                        .hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/profiles", "/api/profiles/**")
                        .hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.PUT, "/api/profiles", "/api/profiles/**")
                        .hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.DELETE, "/api/profiles", "/api/profiles/**")
                        .hasRole("ADMIN")
                // Назначение профилей на узел дерева: политика парка — ADMIN/OPERATOR,
                // чтение доступно всем ролям (наследование видно в карточке устройства).
                .requestMatchers(HttpMethod.GET, "/api/groups/*/profiles")
                        .hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.PUT, "/api/groups/*/profiles")
                        .hasAnyRole("ADMIN", "OPERATOR")

                .requestMatchers(HttpMethod.GET, "/api/applications/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/applications/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.PUT, "/api/applications/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.DELETE, "/api/applications/**").hasRole("ADMIN")

                // Пакеты приложений (Application Bundles): чтение — все роли,
                // создание/изменение/применение — ADMIN/OPERATOR, удаление — ADMIN
                // (дублирует @PreAuthorize контроллера).
                .requestMatchers(HttpMethod.GET, "/api/bundles", "/api/bundles/**")
                        .hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/bundles", "/api/bundles/**")
                        .hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.PUT, "/api/bundles", "/api/bundles/**")
                        .hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.DELETE, "/api/bundles", "/api/bundles/**")
                        .hasRole("ADMIN")

                // CA-сертификаты (G9): просмотр — все роли; загрузка/удаление — только ADMIN.
                // Подмена корневого CA подменяет доверие всего парка (04-security-mdm.md §6.3).
                .requestMatchers(HttpMethod.GET, "/api/certificates", "/api/certificates/**")
                        .hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers("/api/certificates", "/api/certificates/**").hasRole("ADMIN")
                // Эндпоинты для файлов
                .requestMatchers(HttpMethod.DELETE, "/api/files/**").hasAnyRole("ADMIN", "OPERATOR")  
                .requestMatchers(HttpMethod.GET, "/api/files/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/files/**").hasAnyRole("ADMIN", "OPERATOR")
              //    .requestMatchers(HttpMethod.POST, "/api/files/upload").permitAll()

                // Все остальное требует аутентификации
                .anyRequest().authenticated()
            )
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .authenticationProvider(authenticationProvider())
            // Единые форматы ошибок доступа: 401 (сессия истекла/невалидна) и 403 (нет прав).
            // Без authenticationEntryPoint анонимный запрос давал 403, а просроченный токен — 500.
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(jsonAuthenticationEntryPoint)
                .accessDeniedHandler(jsonAccessDeniedHandler)
            )
            // Тикет для SSE (EventSource не умеет слать Authorization) — до JWT-фильтра.
            .addFilterBefore(eventTicketAuthFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(licenseGuard, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
        authProvider.setUserDetailsService(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        // Origins — из конфигурации (не хардкодим внутренние адреса).
        List<String> origins = Arrays.stream(allowedOriginsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
        configuration.setAllowedOrigins(origins);

        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));

        // Явный список заголовков вместо "*": при allowCredentials(true) шаблон "*"
        // небезопасен (и фактически не полностью поддерживается спецификацией CORS).
        configuration.setAllowedHeaders(Arrays.asList(
                "Authorization",
                "Content-Type",
                "Accept",
                "Origin",
                "X-Requested-With",
                "X-Signature",
                "X-Timestamp",
                "X-CPU-Arch"
        ));

        configuration.setAllowCredentials(true);
        configuration.setExposedHeaders(Arrays.asList("Authorization", "X-Response-Signature"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
