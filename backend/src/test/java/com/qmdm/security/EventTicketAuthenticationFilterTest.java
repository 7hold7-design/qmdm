package com.qmdm.security;

import com.qmdm.event.EventTicketService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Тесты авторизации SSE-потока по одноразовому тикету.
 *
 * <p>Проверяем контракт, критичный для безопасности: тикет аутентифицирует только
 * {@code /api/events/stream}, одноразовый, а запросы без тикета остаются анонимными
 * (дальше их отклонит {@code SecurityConfig}).
 */
class EventTicketAuthenticationFilterTest {

    private EventTicketService ticketService;
    private UserDetailsService userDetailsService;
    private EventTicketAuthenticationFilter filter;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        ticketService = new EventTicketService();
        org.springframework.test.util.ReflectionTestUtils.setField(ticketService, "ticketTtlMs", 30_000L);
        userDetailsService = mock(UserDetailsService.class);
        filter = new EventTicketAuthenticationFilter(ticketService, userDetailsService);
        chain = mock(FilterChain.class);
    }

    private UserDetails user(String name, String... authorities) {
        return User.withUsername(name)
                .password("x")
                .authorities(List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList())
                .build();
    }

    private String issueTicket(String username) {
        return ticketService.issue(new UsernamePasswordAuthenticationToken(
                username, null, List.of())).getTicket();
    }

    @Test
    @DisplayName("Фильтр применяется только к /api/events/stream")
    void appliesOnlyToStreamPath() {
        assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/devices")));
        assertFalse(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/events/stream")));
    }

    @Test
    @DisplayName("Валидный тикет аутентифицирует поток (роли берутся из UserDetails)")
    void validTicketAuthenticates() throws Exception {
        String ticket = issueTicket("operator");
        when(userDetailsService.loadUserByUsername("operator"))
                .thenReturn(user("operator", "ROLE_OPERATOR", "device:read"));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/events/stream");
        request.setParameter("ticket", ticket);

        assertDoesNotThrow(() -> filter.doFilterInternal(request, new MockHttpServletResponse(), chain));

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth, "тикет должен установить Authentication");
        assertEquals("operator", auth.getName());
        assertTrue(auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_OPERATOR")));
    }

    @Test
    @DisplayName("Тикет одноразовый: повторное подключение остаётся анонимным")
    void ticketCannotBeReused() throws Exception {
        String ticket = issueTicket("admin");
        when(userDetailsService.loadUserByUsername(anyString()))
                .thenReturn(user("admin", "ROLE_ADMIN"));

        MockHttpServletRequest first = new MockHttpServletRequest("GET", "/api/events/stream");
        first.setParameter("ticket", ticket);
        filter.doFilterInternal(first, new MockHttpServletResponse(), chain);
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());

        // Клиент отвалился и пробует переподключиться тем же тикетом — доступа быть не должно.
        SecurityContextHolder.clearContext();
        MockHttpServletRequest second = new MockHttpServletRequest("GET", "/api/events/stream");
        second.setParameter("ticket", ticket);
        filter.doFilterInternal(second, new MockHttpServletResponse(), chain);

        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "повторное использование тикета не должно аутентифицировать");
    }

    @Test
    @DisplayName("Запрос без тикета и без Authorization остаётся анонимным")
    void missingTicketStaysAnonymous() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/events/stream");

        filter.doFilterInternal(request, new MockHttpServletResponse(), chain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("Неизвестный тикет не аутентифицирует и не роняет запрос")
    void unknownTicketRejected() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/events/stream");
        request.setParameter("ticket", "not-a-real-ticket");

        assertDoesNotThrow(() -> filter.doFilterInternal(request, new MockHttpServletResponse(), chain));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("Если пользователь удалён — тикет сгорает, но доступ не выдаётся")
    void deletedUserCannotConnect() throws Exception {
        String ticket = issueTicket("ghost");
        when(userDetailsService.loadUserByUsername("ghost"))
                .thenThrow(new org.springframework.security.core.userdetails.UsernameNotFoundException("ghost"));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/events/stream");
        request.setParameter("ticket", ticket);

        assertDoesNotThrow(() -> filter.doFilterInternal(request, new MockHttpServletResponse(), chain));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("При наличии Authorization тикет не расходуется (JWT-путь не ломается)")
    void authorizationHeaderTakesPrecedence() throws Exception {
        String ticket = issueTicket("admin");

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/events/stream");
        request.setParameter("ticket", ticket);
        request.addHeader("Authorization", "Bearer some-jwt");

        filter.doFilterInternal(request, new MockHttpServletResponse(), chain);

        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "аутентификацию по JWT выполняет JwtAuthenticationFilter, фильтр тикета не активен");
        assertEquals("admin", ticketService.consume(ticket), "тикет должен остаться целым");
    }
}
