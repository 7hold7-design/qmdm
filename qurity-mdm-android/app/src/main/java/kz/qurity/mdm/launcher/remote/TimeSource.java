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
 * Часы для логики сессии (G10): чистый интерфейс без Android-зависимостей.
 *
 * <p><b>Зачем абстракция.</b> {@code android.os.SystemClock} в JVM-тестах не работает
 * («not mocked»), поэтому логика, привязанная к нему напрямую, была бы непроверяемой —
 * а именно здесь живут решения «пора отправлять кадр» и «сессия истекла». С подменяемыми
 * часами эти решения проверяются детерминированно: тест сам «двигает время», без ожиданий.
 *
 * <p>Боевая реализация — {@link SystemTimeSource} (единственное место, знающее про Android).
 */
public interface TimeSource {

    /** Монотонное время с момента загрузки (мс) — для измерения интервалов. */
    long elapsedRealtime();

    /** Время с эпохи (мс) — для сравнения со сроком жизни сессии. */
    long currentTimeMillis();

    /** Пауза; в тестах подменяется, чтобы не ждать реальное время. */
    void sleep(long millis) throws InterruptedException;
}
