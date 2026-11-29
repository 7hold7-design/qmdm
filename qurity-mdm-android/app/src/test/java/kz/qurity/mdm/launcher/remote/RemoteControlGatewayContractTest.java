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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты гейтвея сессии удалённого управления (G10.1b).
 *
 * <p><b>Что здесь главное — различение отказов.</b> {@code claim} может не состояться по двум
 * принципиально разным причинам: сервер <b>отказал</b> (политика запретила снимки, версия
 * Android не подходит — {@code 403}/{@code 409}) или <b>связь не удалась</b> (сеть, {@code 5xx}).
 * В первом случае повтор бессмысленен и вреден (лишние отказы в журнале резервного сервера),
 * во втором — обязателен, иначе устройство «сдаётся» при временном сбое. Именно это
 * поведение и проверяется: смешать эти случаи — значит либо ретраить запрет, либо сдаваться
 * при сбое.
 *
 * <p>Класс гейтвея к Android не привязан (вся платформенная часть — в
 * {@code ServerRemoteSessionGateway}, который здесь не участвует), поэтому тесты идут на JVM.
 */
public class RemoteControlGatewayContractTest {

    @Test
    public void okResultCarriesTokenAndParams() {
        RemoteSessionGateway.RemoteSessionClaim claim = new RemoteSessionGateway.RemoteSessionClaim(
                77L, "tok", 5000L, 3, 854, 854, true, "/rest/remote/stream");

        RemoteSessionGateway.ClaimResult result = RemoteSessionGateway.ClaimResult.ok(claim);

        assertEquals(RemoteSessionGateway.ClaimResult.Status.OK, result.getStatus());
        assertNotNull(result.getClaim());
        assertEquals(77L, result.getClaim().getSessionId());
        assertEquals("tok", result.getClaim().getToken());
        assertEquals(5000L, result.getClaim().getExpiresAtMs());
        assertEquals(3, result.getClaim().getFps());
        assertEquals(854, result.getClaim().getMaxWidth());
        // Длинная сторона доходит до сессии (JUnit4: нет перегрузки assertEquals(int,int,String)).
        assertEquals(854, result.getClaim().getMaxLongSide());
        assertTrue(result.getClaim().isInjectionAllowed());
        assertNull(result.getMessage());
    }

    @Test
    public void rejectedResultHasNoClaimAndIsNotRetryable() {
        // Решение сервера (политика/версия): токена нет, «повторить» не предлагается.
        RemoteSessionGateway.ClaimResult result =
                RemoteSessionGateway.ClaimResult.rejected("Сессия отклонена сервером (403)");

        assertEquals(RemoteSessionGateway.ClaimResult.Status.REJECTED, result.getStatus());
        assertNull(result.getClaim());
        assertNotNull(result.getMessage());
    }

    @Test
    public void retryableResultCarriesReason() {
        // Сетевой сбой: токена нет, но попытка имеет смысл (в т.ч. на резервном сервере).
        RemoteSessionGateway.ClaimResult result =
                RemoteSessionGateway.ClaimResult.retryable("ConnectException");

        assertEquals(RemoteSessionGateway.ClaimResult.Status.RETRYABLE, result.getStatus());
        assertNull(result.getClaim());
        assertEquals("ConnectException", result.getMessage());
    }

    @Test
    public void statusesAreDistinct() {
        // Защита от «схлопывания» смыслов: если REJECTED и RETRYABLE совпадут, обработка
        // перестанет различать «сервер запретил» и «сеть отвалилась».
        assertFalse(RemoteSessionGateway.ClaimResult.Status.OK
                == RemoteSessionGateway.ClaimResult.Status.RETRYABLE);
        assertFalse(RemoteSessionGateway.ClaimResult.Status.REJECTED
                == RemoteSessionGateway.ClaimResult.Status.RETRYABLE);
        assertFalse(RemoteSessionGateway.ClaimResult.Status.OK
                == RemoteSessionGateway.ClaimResult.Status.REJECTED);
    }

    @Test
    public void claimWithoutInjectionRightIsStillValid() {
        // Оператору сервер выдаёт сессию БЕЗ права управления: это нормальный результат,
        // а не отказ — иначе панель не смогла бы даже посмотреть экран.
        RemoteSessionGateway.RemoteSessionClaim claim = new RemoteSessionGateway.RemoteSessionClaim(
                1L, "tok", 1000L, 1, 320, 320, false, "/rest/remote/stream");

        RemoteSessionGateway.ClaimResult result = RemoteSessionGateway.ClaimResult.ok(claim);

        assertEquals(RemoteSessionGateway.ClaimResult.Status.OK, result.getStatus());
        assertFalse(result.getClaim().isInjectionAllowed());
    }

    // ================= Адрес потока =================

    @Test
    public void httpsBecomesWss() {
        // WebSocket по https-адресу не установится: схема обязана быть wss.
        String url = OkHttpTransportChannel.buildStreamUrl(
                "https://hmdm.example.kz", "/rest/remote/stream", "tok");

        assertTrue(url.startsWith("wss://"));
        assertTrue(url.contains("/rest/remote/stream"));
        assertTrue(url.contains("token=tok"));
    }

    @Test
    public void httpBecomesWsForLocalDebug() {
        // Локальная LAN-отладка ходит по http — схема должна стать ws, иначе соединения не будет.
        String url = OkHttpTransportChannel.buildStreamUrl(
                "http://192.168.1.10:8080", "/rest/remote/stream", "tok");

        assertTrue(url.startsWith("ws://"));
    }

    @Test
    public void trailingSlashDoesNotDoubleUp() {
        // Лишний «//» в пути ломает маршрутизацию на сервере — это частая ошибка склейки.
        String url = OkHttpTransportChannel.buildStreamUrl(
                "https://hmdm.example.kz/", "/rest/remote/stream", "tok");

        assertFalse(url.contains("//rest"));
    }

    @Test
    public void missingPartsProduceNoUrl() {
        // Неполные данные — не «полусоединение», а отказ: строить адрес не из чего.
        assertNull(OkHttpTransportChannel.buildStreamUrl(null, "/rest/remote/stream", "tok"));
        assertNull(OkHttpTransportChannel.buildStreamUrl("https://h", null, "tok"));
        assertNull(OkHttpTransportChannel.buildStreamUrl("https://h", "/rest/remote/stream", null));
    }
}
