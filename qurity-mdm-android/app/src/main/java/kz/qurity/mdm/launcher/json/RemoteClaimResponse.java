/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Ответ на заявку готовности к сессии (G10): одноразовый токен и параметры сессии.
 *
 * <p><b>Токен — секрет момента.</b> Он не логируется, живёт до {@link #expiresAt} и
 * используется один раз при подключении к потоку. Повторный {@code claim} (после сбоя сети)
 * выдаёт новый токен — это штатный путь ретрая, в отличие от {@code config}, который
 * токен не отдаёт вовсе.
 *
 * <p><b>Почему параметры приходят от сервера, а не задаются клиентом.</b> Частота кадров
 * ограничена платформой: {@code takeScreenshot} отклоняет слишком частые вызовы (замер:
 * без паузы проходит 1 кадр из 10, при 300 мс — 10 из 10). Поэтому {@link #fps} и
 * {@link #maxWidth} — значения сервера, которые клиент обязан соблюдать.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class RemoteClaimResponse {

    /** Идентификатор сессии (для отчёта о закрытии). */
    private Long sessionId;

    /** Одноразовый токен подключения к потоку. */
    private String sessionToken;

    /** Срок жизни сессии (epoch millis) — к этому времени устройство обязано закрыться. */
    private long expiresAt;

    /** Срок жизни в ISO-8601 (для логов; секрета не содержит). */
    private String expiresAtIso;

    /** Частота кадров, которую следует держать (серверное значение). */
    private int fps;

    /** Максимальная ширина кадра (px). Legacy-поле: сохранено для обратной совместимости. */
    private int maxWidth;

    /**
     * Максимальная <b>длинная сторона</b> кадра (px) — исправление техдолга №38.
     *
     * <p>Ограничение по ширине не ограничивало площадь: портретный экран давал кадр в разы
     * тяжелее ландшафтного. Новые сборки уменьшают кадр по длинной стороне. Если сервер
     * (старой версии) поля не прислал, оно остаётся 0 — клиент берёт {@link #maxWidth}.
     */
    private int maxLongSide;

    /**
     * Разрешено ли управление (инъекция). {@code false} — режим «только показ»:
     * жесты и текст не выполняются, даже если придут от панели.
     */
    private boolean injectionAllowed;

    /** Путь потока (относительный) — устройство подключается к нему, добавив токен. */
    private String streamPath;

    public Long getSessionId() {
        return sessionId;
    }

    public void setSessionId(Long sessionId) {
        this.sessionId = sessionId;
    }

    public String getSessionToken() {
        return sessionToken;
    }

    public void setSessionToken(String sessionToken) {
        this.sessionToken = sessionToken;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(long expiresAt) {
        this.expiresAt = expiresAt;
    }

    public String getExpiresAtIso() {
        return expiresAtIso;
    }

    public void setExpiresAtIso(String expiresAtIso) {
        this.expiresAtIso = expiresAtIso;
    }

    public int getFps() {
        return fps;
    }

    public void setFps(int fps) {
        this.fps = fps;
    }

    public int getMaxWidth() {
        return maxWidth;
    }

    public void setMaxWidth(int maxWidth) {
        this.maxWidth = maxWidth;
    }

    public int getMaxLongSide() {
        return maxLongSide;
    }

    public void setMaxLongSide(int maxLongSide) {
        this.maxLongSide = maxLongSide;
    }

    public boolean isInjectionAllowed() {
        return injectionAllowed;
    }

    public void setInjectionAllowed(boolean injectionAllowed) {
        this.injectionAllowed = injectionAllowed;
    }

    public String getStreamPath() {
        return streamPath;
    }

    public void setStreamPath(String streamPath) {
        this.streamPath = streamPath;
    }
}
