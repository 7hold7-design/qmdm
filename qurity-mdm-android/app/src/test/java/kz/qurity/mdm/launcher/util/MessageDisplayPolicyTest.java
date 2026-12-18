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

package kz.qurity.mdm.launcher.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import kz.qurity.mdm.launcher.json.LocalMessage;

/**
 * Тесты правил показа сообщений администратора (чистая логика, без Android).
 *
 * <p>Правила проверяются здесь, а не глазами на устройстве: ошибка означает либо невыданное
 * важное объявление, либо бесконечно всплывающее окно.
 */
public class MessageDisplayPolicyTest {

    private static final long NOW = 1_700_000_000_000L;

    @Test
    public void notShownAndNotExpiredIsShown() {
        assertTrue(MessageDisplayPolicy.shouldShow(0L, NOW, false, false, false));
        assertTrue(MessageDisplayPolicy.shouldShow(NOW + 60_000L, NOW, false, false, true));
    }

    @Test
    public void expiredIsNeverShown() {
        assertFalse(MessageDisplayPolicy.shouldShow(NOW - 1L, NOW, false, false, false));
        // Даже если оно не показывалось и требует подтверждения.
        assertFalse(MessageDisplayPolicy.shouldShow(NOW - 1L, NOW, false, false, true));
    }

    @Test
    public void shownWithoutAckRequirementIsNotRepeated() {
        assertFalse(MessageDisplayPolicy.shouldShow(0L, NOW, true, false, false));
    }

    @Test
    public void shownWithAckRequirementIsRepeatedUntilRead() {
        assertTrue(MessageDisplayPolicy.shouldShow(0L, NOW, true, false, true));
        assertFalse(MessageDisplayPolicy.shouldShow(0L, NOW, true, true, true));
    }

    @Test
    public void zeroExpiryMeansNoDeadline() {
        assertFalse(MessageDisplayPolicy.isExpired(0L, NOW));
        assertTrue(MessageDisplayPolicy.isExpired(NOW - 1L, NOW));
        assertFalse(MessageDisplayPolicy.isExpired(NOW + 1L, NOW));
    }

    @Test
    public void severityIsNormalizedToKnownSet() {
        assertEquals("INFO", MessageDisplayPolicy.normalizeSeverity(null));
        assertEquals("INFO", MessageDisplayPolicy.normalizeSeverity("bogus"));
        assertEquals("WARNING", MessageDisplayPolicy.normalizeSeverity(" warning "));
        assertEquals("CRITICAL", MessageDisplayPolicy.normalizeSeverity("critical"));
    }

    @Test
    public void clipShortensLongText() {
        assertEquals("привет", MessageDisplayPolicy.clip("  привет  ", 100));
        assertEquals("прив…", MessageDisplayPolicy.clip("привет", 4));
        assertNull(MessageDisplayPolicy.clip(null, 10));
    }

    @Test
    public void logDescriptionContainsNoMessageText() {
        String body = "секретный текст объявления";
        LocalMessage message = new LocalMessage();
        message.setMessageId("m-1");
        message.setSeverity("WARNING");
        message.setText(body);
        message.setRequireAck(true);

        String description = MessageDisplayPolicy.describeForLog(message);

        assertTrue(description.contains("m-1"));
        assertTrue(description.contains("WARNING"));
        assertTrue(description.contains("textLength=" + body.length()));
        // Главное правило: текста в логе нет (04-security-mdm.md §1.2).
        assertFalse(description.contains("секретный"));
    }
}
