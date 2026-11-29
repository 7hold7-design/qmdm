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
 * Источник кадров удалённого управления (G10).
 *
 * <p><b>Зачем интерфейс, а не сразу код со снимком экрана.</b> Сессия — это сеть, состояние,
 * таймауты и обработка ошибок; логику хочется проверять без устройства. С интерфейсом
 * подставляется фейковый источник, и тесты на JVM проверяют «сессия закрывается, когда
 * кадры перестали приходить», «TTL срабатывает», «инъекция запрещена» — то есть то, где
 * ошибки и живут.
 *
 * <p>Тот же приём уже принят в проекте: {@code ArtifactStorage} на сервере,
 * {@code FileAccessPolicy} на клиенте.
 */
public interface FrameSource {

    /**
     * Готов ли источник отдавать кадры.
     *
     * <p>{@code false}, если accessibility-сервис не подключён: сессия в этом состоянии
     * бессмысленна (снимать нечем), и её следует закрыть, а не ждать кадров.
     */
    boolean isReady();

    /**
     * Делает один кадр и возвращает его в виде JPEG.
     *
     * <p>Синхронный вызов: реализация сама ждёт callback системы с таймаутом. Возврат
     * {@code null} означает «кадр не получен» — это <b>штатная</b> ситуация (платформа
     * отклоняет слишком частые снимки), и она не должна приводить к закрытию сессии,
     * пока такие отказы единичны.
     */
    Frame capture();

    /** Один кадр: байты JPEG и его габариты. */
    final class Frame {
        private final byte[] jpeg;
        private final int width;
        private final int height;

        public Frame(byte[] jpeg, int width, int height) {
            this.jpeg = jpeg;
            this.width = width;
            this.height = height;
        }

        public byte[] getJpeg() {
            return jpeg;
        }

        public int getWidth() {
            return width;
        }

        public int getHeight() {
            return height;
        }
    }
}
