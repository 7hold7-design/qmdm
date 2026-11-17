package com.qmdm.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
    private final EventTicketAuthenticationFilter eventTicketAuthFilter;

    /**
     * Разрешённые origin панели (CSV). Значения — только из конфигурации окружения,
     * чтобы не хранить внутренние адреса в коде.
     */
    @Value("${qmdm.security.cors.allowed-origins:http://localhost:3000,http://localhost:5173,http://frontend:3000}")
    private String allowedOriginsCsv;

    @Bean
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
                .requestMatchers(HttpMethod.GET, "/api/reports/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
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
                // Эндпоинты для конфигураций
                .requestMatchers(HttpMethod.GET, "/api/configurations/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/configurations/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.PUT, "/api/configurations/**").hasAnyRole("ADMIN", "OPERATOR")
              //  .requestMatchers(HttpMethod.PUT, "/api/configurations/**").authenticated()
                .requestMatchers(HttpMethod.DELETE, "/api/configurations/**").hasRole("ADMIN")
                
                .requestMatchers(HttpMethod.GET, "/api/applications/**").hasAnyRole("ADMIN", "OPERATOR", "VIEWER")
                .requestMatchers(HttpMethod.POST, "/api/applications/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.PUT, "/api/applications/**").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.DELETE, "/api/applications/**").hasRole("ADMIN")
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
            // Тикет для SSE (EventSource не умеет слать Authorization) — до JWT-фильтра.
            .addFilterBefore(eventTicketAuthFilter, UsernamePasswordAuthenticationFilter.class)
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
                "X-Request-Signature",
                "X-CPU-Arch"
        ));

        configuration.setAllowCredentials(true);
        configuration.setExposedHeaders(Arrays.asList("Authorization", "X-Response-Signature"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
