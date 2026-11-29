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

package kz.qurity.mdm.launcher.remote;

/**
 * Получение параметров сессии от сервера (G10).
 *
 * <p><b>Зачем интерфейс.</b> Связка «подтверди готовность → получи токен → открой поток →
 * отчитайся о закрытии» состоит из сетевых вызовов к контуру устройств. Проверять её на
 * живом сервере дорого, а на фейке — дёшево и воспроизводимо: можно смоделировать отказ
 * политики (`403`), отсутствие сессии (`404`) и обрыв ретрая, не поднимая ничего.
 *
 * <p>Реализация — {@code ServerRemoteSessionGateway} (через {@code ServerService} с
 * HMAC-подписью и обязательным fallback на вторичный сервер).
 */
public interface RemoteSessionGateway {

    /**
     * Результат подтверждения готовности.
     *
     * <p>{@code claim} может вернуть не только успех: сервер отказывает, если политика
     * изменилась (снимки запретили), сессия исчезла или версия Android не подходит. Различать
     * эти случаи обязательно: «сервер отказал» и «сеть отвалилась» требуют разных действий
     * (в первом случае повторять бессмысленно).
     */
    final class ClaimResult {
        /** Тип результата. */
        public enum Status {
            /** Есть токен и параметры — можно подключаться. */
            OK,
            /** Отказ по политике/версии (`403`/`409`) — повтор бессмысленен. */
            REJECTED,
            /** Сетевой сбой или `5xx`/`404` — имеет смысл повторить. */
            RETRYABLE
        }

        private final Status status;
        private final RemoteSessionClaim claim;
        private final String message;

        private ClaimResult(Status status, RemoteSessionClaim claim, String message) {
            this.status = status;
            this.claim = claim;
            this.message = message;
        }

        public static ClaimResult ok(RemoteSessionClaim claim) {
            return new ClaimResult(Status.OK, claim, null);
        }

        public static ClaimResult rejected(String message) {
            return new ClaimResult(Status.REJECTED, null, message);
        }

        public static ClaimResult retryable(String message) {
            return new ClaimResult(Status.RETRYABLE, null, message);
        }

        public Status getStatus() {
            return status;
        }

        public RemoteSessionClaim getClaim() {
            return claim;
        }

        public String getMessage() {
            return message;
        }
    }

    /** Параметры сессии, полученные от сервера (токен + лимиты + срок). */
    final class RemoteSessionClaim {
        private final long sessionId;
        private final String token;
        private final long expiresAtMs;
        private final int fps;
        private final int maxWidth;
        private final int maxLongSide;
        private final boolean injectionAllowed;
        private final String streamPath;

        public RemoteSessionClaim(long sessionId, String token, long expiresAtMs,
                                  int fps, int maxWidth, int maxLongSide, boolean injectionAllowed,
                                  String streamPath) {
            this.sessionId = sessionId;
            this.token = token;
            this.expiresAtMs = expiresAtMs;
            this.fps = fps;
            this.maxWidth = maxWidth;
            this.maxLongSide = maxLongSide;
            this.injectionAllowed = injectionAllowed;
            this.streamPath = streamPath;
        }

        public long getSessionId() {
            return sessionId;
        }

        public String getToken() {
            return token;
        }

        public long getExpiresAtMs() {
            return expiresAtMs;
        }

        public int getFps() {
            return fps;
        }

        public int getMaxWidth() {
            return maxWidth;
        }

        /**
         * Максимальная длинная сторона кадра (техдолг №38).
         *
         * <p>Если сервер старой версии это поле не прислал (0), возвращается {@link #maxWidth}:
         * клиент обязан работать и с прежним сервером, но тогда ограничение будет по ширине —
         * то есть ровно то поведение, что было до исправления. Ноль не должен приводить к
         * «безлимитному» кадру.
         */
        public int getMaxLongSide() {
            return maxLongSide > 0 ? maxLongSide : maxWidth;
        }

        public boolean isInjectionAllowed() {
            return injectionAllowed;
        }

        public String getStreamPath() {
            return streamPath;
        }
    }

    /** Подтверждает готовность устройства и получает токен сессии. */
    ClaimResult claim();

    /** Отчитывается о закрытии: причина и агрегат кадров (без содержимого). */
    void close(RemoteControlSession.CloseReason reason, long framesSent, String errorMessage);

    /** Адрес потока (схема {@code wss}) для подключения. */
    String streamUrl(RemoteSessionClaim claim);
}
