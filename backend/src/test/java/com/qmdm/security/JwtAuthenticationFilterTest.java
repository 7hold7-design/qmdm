package com.qmdm.security;

import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Тесты {@link JwtAuthenticationFilter} после исправления дефекта «сессия не продлевается».
 *
 * <p><b>Что фиксируется.</b> Ранее {@code extractUsername(...)} вызывался без обработки:
 * {@code ExpiredJwtException} пробрасывалось до {@code /error} и клиент получал {@code 500}
 * вместо {@code 401}. Тест проверяет, что фильтр <b>не бросает</b> исключение ни на одном
 * пути и корректно проставляет атрибут причины для точки входа.
 */
class JwtAuthenticationFilterTest {

    private JwtService jwtService;
    private UserDetailsService userDetailsService;
    private JwtAuthenticationFilter filter;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        jwtService = mock(JwtService.class);
        userDetailsService = mock(UserDetailsService.class);
        filter = new JwtAuthenticationFilter(jwtService, userDetailsService);
        chain = mock(FilterChain.class);
    }

    private UserDetails user(String name, String... authorities) {
        return User.withUsername(name)
                .password("x")
                .authorities(List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList())
                .build();
    }

    private MockHttpServletRequest bearer(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/devices");
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    @Test
    @DisplayName("Нет заголовка Authorization — фильтр молча пропускает запрос (не 500)")
    void noHeaderPassesThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/devices");
        assertDoesNotThrow(() -> filter.doFilterInternal(request, new MockHttpServletResponse(), chain));
        assertNull(request.getAttribute(JwtAuthenticationFilter.ATTR_REASON));
    }

    @Test
    @DisplayName("Просроченный токен НЕ бросает исключение и помечает причину 'expired'")
    void expiredTokenDoesNotThrow() throws Exception {
        when(jwtService.extractUsername(anyString())).thenThrow(new io.jsonwebtoken.ExpiredJwtException(null, null, "expired"));

        MockHttpServletRequest request = bearer("expired.jwt.token");
        assertDoesNotThrow(() -> filter.doFilterInternal(request, new MockHttpServletResponse(), chain));

        assertEquals(JwtAuthenticationFilter.REASON_EXPIRED,
                request.getAttribute(JwtAuthenticationFilter.ATTR_REASON));
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "просроченный токен не должен аутентифицировать");
    }

    @Test
    @DisplayName("Невалидный токен (JwtException) помечает причину 'invalid' и не бросает")
    void invalidTokenDoesNotThrow() throws Exception {
        when(jwtService.extractUsername(anyString())).thenThrow(new JwtException("bad signature"));

        MockHttpServletRequest request = bearer("broken.jwt.token");
        assertDoesNotThrow(() -> filter.doFilterInternal(request, new MockHttpServletResponse(), chain));

        assertEquals(JwtAuthenticationFilter.REASON_INVALID,
                request.getAttribute(JwtAuthenticationFilter.ATTR_REASON));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("Валидный токен аутентифицирует пользователя (регрессия не сломана)")
    void validTokenAuthenticates() throws Exception {
        when(jwtService.extractUsername("good")).thenReturn("admin");
        UserDetails details = user("admin", "ROLE_ADMIN");
        when(userDetailsService.loadUserByUsername("admin")).thenReturn(details);
        when(jwtService.isTokenValid(anyString(), any())).thenReturn(true);

        MockHttpServletRequest request = bearer("good");
        filter.doFilterInternal(request, new MockHttpServletResponse(), chain);

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth);
        assertEquals("admin", auth.getName());
        assertNull(request.getAttribute(JwtAuthenticationFilter.ATTR_REASON));
    }

    @Test
    @DisplayName("Пользователь удалён — lookup падает, но фильтр не бросает (причина 'invalid')")
    void deletedUserDoesNotThrow() throws Exception {
        when(jwtService.extractUsername("good")).thenReturn("ghost");
        when(userDetailsService.loadUserByUsername("ghost"))
                .thenThrow(new org.springframework.security.core.userdetails.UsernameNotFoundException("ghost"));

        MockHttpServletRequest request = bearer("good");
        assertDoesNotThrow(() -> filter.doFilterInternal(request, new MockHttpServletResponse(), chain));

        assertEquals(JwtAuthenticationFilter.REASON_INVALID,
                request.getAttribute(JwtAuthenticationFilter.ATTR_REASON));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
