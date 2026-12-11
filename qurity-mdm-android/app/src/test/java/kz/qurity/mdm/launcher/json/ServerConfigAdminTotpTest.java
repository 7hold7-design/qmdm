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

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Поле kill-switch второго фактора (TOTP, V46) в DTO конфигурации устройства.
 *
 * <p><b>Зачем.</b> Поле инициализировано {@code true}: если сервер (старая панель или старый
 * backend) поле не прислал, Jackson его не перезапишет, и второй фактор останется разрешённым.
 * Обратный дефолт ({@code false}) молча снимал бы второй фактор у всего парка после обновления
 * клиента — это самый опасный случай, и он закрыт тестом.
 */
public class ServerConfigAdminTotpTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void missingFieldKeepsTotpAllowed() throws Exception {
        ServerConfig config = mapper.readValue("{\"title\":\"qmdm\"}", ServerConfig.class);
        assertTrue("отсутствие поля должно означать «не мешать», а не снятие второго фактора",
                config.isAdminTotpAllowed());
    }

    @Test
    public void explicitFalseDisablesTotp() throws Exception {
        ServerConfig config = mapper.readValue("{\"adminTotpAllowed\":false}", ServerConfig.class);
        assertFalse(config.isAdminTotpAllowed());
    }

    @Test
    public void freshInstanceAllowsTotpByDefault() {
        assertTrue(new ServerConfig().isAdminTotpAllowed());
    }
}

