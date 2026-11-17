package com.qmdm.security;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Обёртка запроса, позволяющая прочитать тело <b>несколько раз</b>.
 *
 * <p>Нужна для проверки HMAC-подписи: фильтр читает тело, чтобы построить каноническую
 * строку, а затем контроллер обязан получить то же тело повторно.
 * {@code ContentCachingRequestWrapper} из Spring так не умеет — он кэширует байты для
 * {@code getContentAsByteArray()}, но его {@code InputStream} одноразовый, из-за чего
 * контроллер получал {@code 400 Required request body is missing}.
 *
 * <p>Класс хранит копию тела и на каждый {@link #getInputStream()} отдаёт новый поток.
 */
public class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {

    private final byte[] body;

    public CachedBodyHttpServletRequest(HttpServletRequest request, byte[] body) {
        super(request);
        this.body = body != null ? body : new byte[0];
    }

    @Override
    public ServletInputStream getInputStream() {
        final ByteArrayInputStream delegate = new ByteArrayInputStream(body);
        return new ServletInputStream() {
            @Override
            public boolean isFinished() {
                return delegate.available() == 0;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(ReadListener readListener) {
                // Non-async: слушатель не используется
            }

            @Override
            public int read() {
                return delegate.read();
            }
        };
    }

    @Override
    public BufferedReader getReader() throws IOException {
        return new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(body), StandardCharsets.UTF_8));
    }

    @Override
    public int getContentLength() {
        return body.length;
    }

    @Override
    public long getContentLengthLong() {
        return body.length;
    }

    /** Тело запроса как строка (используется для построения подписи). */
    public String getBodyAsString() {
        return new String(body, StandardCharsets.UTF_8);
    }
}
