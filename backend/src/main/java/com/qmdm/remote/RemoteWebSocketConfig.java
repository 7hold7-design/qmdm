package com.qmdm.remote;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * Конфигурация WebSocket для сессий удалённого управления (G10, R20).
 *
 * <p><b>Почему «голый» {@code WebSocketHandler}, а не STOMP.</b> Протокол сессии минимален:
 * двоичные кадры в одну сторону, короткие текстовые команды в другую. STOMP добавил бы
 * брокер-посредник, назначения ({@code /topic/...}) и собственный формат кадров — то есть
 * накладные расходы и ещё один слой, который надо защищать, при нулевой пользе для
 * двусторонней пары «устройство ↔ панель». Разбор — {@code adr-004}.
 *
 * <p><b>Аутентификация — в интерсепторе</b> ({@link RemoteSessionHandshakeInterceptor}):
 * он отклоняет рукопожатие <b>до</b> создания сокета, поэтому неаутентифицированные
 * запросы не открывают соединение вообще.
 *
 * <p><b>Лимит размера сообщения ЗАДАЁТСЯ КОНТЕЙНЕРУ — и это обязательно.</b>
 * По умолчанию Tomcat принимает сообщение не более <b>8 КБ</b>. Реальный кадр с устройства
 * больше: замер на живом прогоне дал <b>134 708 байт</b> (портретный экран 854×1850 при
 * JPEG q60), после чего соединение рвалось сразу после открытия с сообщением
 * {@code No async message support and buffer too small. Buffer size: [8,192]}.
 * Ошибка коварна тем, что выглядит как «сессия закрылась сама»: панель получает отказ
 * «сессия не активна» и кадров не видит, а причина — только в логе сервера.
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class RemoteWebSocketConfig implements WebSocketConfigurer {

    /**
     * Предел размера кадра: защита от «залива» памяти, с запасом над реальным кадром.
     *
     * <p>По замеру на RF8N90KMN9J кадр 854×1850 q60 — около 131 КБ; 2 МБ даёт ~15-кратный
     * запас (разные экраны и «шумный» контент) и при этом отсекает многомегабайтные отправки.
     */
    private static final int MAX_FRAME_SIZE = 2 * 1024 * 1024;

    /** Текст — только короткие команды ввода (сотни байт), поэтому 64 КБ с большим запасом. */
    private static final int MAX_INPUT_SIZE = 64 * 1024;

    private final RemoteSessionWebSocketHandler handler;
    private final RemoteSessionHandshakeInterceptor handshakeInterceptor;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Путь живёт в контуре /rest/**, который уже открыт (permitAll) — и это осознанно:
        // авторизация выполняется токеном/тикетом в интерсепторе, а не Spring Security.
        // Панель и устройство подключаются с разных origin, поэтому проверку origin здесь
        // не ставим: браузерная панель отдаётся тем же доменом, а устройство — не браузер.
        registry.addHandler(handler, RemoteSessionWebSocketHandler.PATH)
                .addInterceptors(handshakeInterceptor)
                .setAllowedOriginPatterns("*");
    }

    /**
     * Лимиты буферов WebSocket-контейнера (Tomcat).
     *
     * <p>Без этого метода значения-константы остаются «на бумаге»: контейнер продолжает
     * работать с дефолтными 8 КБ, и первый же реальный кадр разрывает соединение. Именно так
     * дефект и проявился — только на живом прогоне (статическая проверка конфигурации его
     * не видела, потому что обработчик и интерсептор работали корректно).
     */
    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxBinaryMessageBufferSize(MAX_FRAME_SIZE);
        container.setMaxTextMessageBufferSize(MAX_INPUT_SIZE);
        return container;
    }

    /** Доступно тестам/диагностике: фактический предел кадра. */
    public static int maxMessageSize() {
        return MAX_FRAME_SIZE;
    }
}

