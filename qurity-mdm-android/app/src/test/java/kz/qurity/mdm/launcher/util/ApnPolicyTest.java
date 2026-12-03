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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Тесты правила применения APN ({@link ApnPolicy}).
 *
 * <p>Почему это важные тесты, а не «формальность»: ошибка в планировании приводит либо к
 * перезаписи системных точек доступа на каждой синхронизации конфигурации (лишние обращения
 * к телефонии), либо к тому, что изменённый администратором APN не доедет до устройства
 * (мобильная связь останется на прежних параметрах). Проверить это на живом устройстве
 * визуально нельзя — обе ситуации выглядят как «всё работает».
 */
public class ApnPolicyTest {

    private static ApnPolicy.Entry entry(String key, String signature) {
        return new ApnPolicy.Entry(key, signature);
    }

    private static ApnPolicy.ExistingApn existing(int id, String key, String signature) {
        return new ApnPolicy.ExistingApn(id, key, signature);
    }

    private static List<ApnPolicy.ExistingApn> existingList(ApnPolicy.ExistingApn... items) {
        return new ArrayList<>(Arrays.asList(items));
    }

    // ================= планирование =================

    @Test
    public void missingEntriesAreAdded() {
        ApnPolicy.Plan plan = ApnPolicy.plan(
                Collections.singletonList(entry("internet", "sig-1")),
                Collections.<ApnPolicy.ExistingApn>emptyList());

        assertEquals(1, plan.adds.size());
        assertEquals("internet", plan.adds.get(0));
        assertTrue(plan.updates.isEmpty());
        assertTrue(plan.removes.isEmpty());
        assertFalse(plan.isNoop());
    }

    @Test
    public void changedEntryIsUpdated() {
        ApnPolicy.Plan plan = ApnPolicy.plan(
                Collections.singletonList(entry("internet", "sig-new")),
                existingList(existing(7, "internet", "sig-old")));

        assertEquals(1, plan.updates.size());
        assertEquals(7, plan.updates.get(0).id);
        assertTrue(plan.adds.isEmpty());
        assertTrue(plan.removes.isEmpty());
    }

    @Test
    public void identicalEntryIsNotRewritten() {
        // Синхронизация конфигурации идёт при каждом подключении: без этой проверки
        // системная запись перезаписывалась бы постоянно, хотя ничего не изменилось.
        ApnPolicy.Plan plan = ApnPolicy.plan(
                Collections.singletonList(entry("internet", "same")),
                existingList(existing(3, "internet", "same")));

        assertTrue(plan.isNoop());
    }

    @Test
    public void removedFromConfigurationIsDeletedOnDevice() {
        ApnPolicy.Plan plan = ApnPolicy.plan(
                Collections.<ApnPolicy.Entry>emptyList(),
                existingList(existing(11, "old-apn", "sig"), existing(12, "older-apn", "sig")));

        assertEquals(2, plan.removes.size());
        assertTrue(plan.removes.contains(11));
        assertTrue(plan.removes.contains(12));
    }

    @Test
    public void duplicateKeysInConfigurationAreCollapsed() {
        // Сервер тоже схлопывает дубликаты, но клиент не должен на это полагаться:
        // две одинаковые системные записи сломали бы сопоставление на следующей синхронизации.
        ApnPolicy.Plan plan = ApnPolicy.plan(
                Arrays.asList(entry("internet", "sig-1"), entry("internet", "sig-2")),
                Collections.<ApnPolicy.ExistingApn>emptyList());

        assertEquals(1, plan.adds.size());
        assertEquals(1, plan.duplicates.size());
    }

    @Test
    public void duplicateEntriesOnDeviceAreCleanedUp() {
        // На устройстве уже есть две записи с одним именем — лишняя должна быть удалена.
        ApnPolicy.Plan plan = ApnPolicy.plan(
                Collections.singletonList(entry("internet", "sig")),
                existingList(existing(1, "internet", "sig"), existing(2, "internet", "sig")));

        assertEquals(1, plan.removes.size());
        assertEquals(2, plan.removes.get(0).intValue());
        assertTrue(plan.adds.isEmpty());
        assertTrue(plan.updates.isEmpty());
    }

    @Test
    public void entriesWithoutKeyAreIgnored() {
        ApnPolicy.Plan plan = ApnPolicy.plan(
                Arrays.asList(entry("", "sig"), entry(null, "sig"), null),
                existingList(existing(5, "", "sig"), null));

        assertTrue(plan.isNoop());
    }

    // ================= ключ сопоставления =================

    @Test
    public void keyIsCaseInsensitiveAndFallsBackToApnName() {
        assertEquals("internet", ApnPolicy.key("Internet", "internet.mts.ru"));
        assertEquals("internet.mts.ru", ApnPolicy.key(null, "internet.mts.ru"));
        assertEquals("internet.mts.ru", ApnPolicy.key("   ", "internet.mts.ru"));
    }

    @Test
    public void keyIsEmptyWhenBothNamesAreMissing() {
        assertEquals("", ApnPolicy.key(null, null));
    }

    @Test
    public void blankValuesAreNormalizedToNull() {
        assertNull(ApnPolicy.trim("   "));
        assertNull(ApnPolicy.trim(null));
        assertEquals("internet.mts.ru", ApnPolicy.trim("  internet.mts.ru  "));
    }

    // ================= нормализация полей =================

    @Test
    public void operatorNumericIsBuiltFromMccAndMnc() {
        assertEquals("40103", ApnPolicy.operatorNumeric("401", "03"));
        assertEquals("401003", ApnPolicy.operatorNumeric("401", "003"));
    }

    @Test
    public void operatorNumericRejectsIncompleteOrNonNumericValues() {
        // MCC всегда 3 цифры, MNC — 2 или 3; «на глаз» достраивать ноль нельзя,
        // иначе запись привязалась бы к чужому оператору.
        assertNull(ApnPolicy.operatorNumeric("40", "03"));
        assertNull(ApnPolicy.operatorNumeric("401", "3"));
        assertNull(ApnPolicy.operatorNumeric("40a", "03"));
        assertNull(ApnPolicy.operatorNumeric(null, "03"));
        assertNull(ApnPolicy.operatorNumeric("401", null));
    }

    @Test
    public void applicableRequiresNameAndAccessPoint() {
        // ApnSetting.Builder падает на записи без имени или без точки доступа, поэтому
        // такие записи пропускаются заранее, а не «на удачу» во время применения.
        assertTrue(ApnPolicy.isApplicable("MTS", "internet.mts.ru"));
        assertFalse(ApnPolicy.isApplicable("MTS", ""));
        assertFalse(ApnPolicy.isApplicable(null, "internet.mts.ru"));
        assertFalse(ApnPolicy.isApplicable("  ", "  "));
    }

    @Test
    public void apnTypesDefaultToDefaultType() {
        assertEquals(ApnPolicy.TYPE_DEFAULT, ApnPolicy.apnTypeBitmask(null));
        assertEquals(ApnPolicy.TYPE_DEFAULT, ApnPolicy.apnTypeBitmask(0));
        assertEquals(ApnPolicy.TYPE_DEFAULT, ApnPolicy.apnTypeBitmask(-5));
    }

    @Test
    public void apnTypesAndNetworkTypesAreLimitedToBitmask() {
        // Маска ограничена 16 битами: всё, что выше, — мусор из конфигурации
        // (обрезаем, но не падаем).
        assertEquals(0x1FFF, ApnPolicy.apnTypeBitmask(0x1FFF));
        assertEquals(0xFFFF, ApnPolicy.apnTypeBitmask(0x1FFFF));
        assertEquals(0, ApnPolicy.networkTypeBitmask(null));
        assertEquals(0, ApnPolicy.networkTypeBitmask(0));
        assertEquals(0xFFFF, ApnPolicy.networkTypeBitmask(0x1FFFF));
    }

    @Test
    public void authAndProtocolAreClamped() {
        assertEquals(ApnPolicy.AUTH_NONE, ApnPolicy.authType(null));
        assertEquals(ApnPolicy.AUTH_NONE, ApnPolicy.authType(9));
        assertEquals(2, ApnPolicy.authType(2));
        assertEquals(ApnPolicy.PROTOCOL_IP, ApnPolicy.protocol(null));
        assertEquals(ApnPolicy.PROTOCOL_IP, ApnPolicy.protocol(3));
        assertEquals(ApnPolicy.PROTOCOL_IPV4V6, ApnPolicy.protocol(2));
    }

    @Test
    public void portIsUnsetWhenOutOfRange() {
        assertEquals(ApnPolicy.PORT_UNSET, ApnPolicy.port(null));
        assertEquals(ApnPolicy.PORT_UNSET, ApnPolicy.port(0));
        assertEquals(ApnPolicy.PORT_UNSET, ApnPolicy.port(70000));
        assertEquals(8080, ApnPolicy.port(8080));
    }

    // ================= секреты =================

    @Test
    public void passwordHashDoesNotContainTheSecret() {
        String hash = ApnPolicy.hashSecret("s3cr3t-password");
        assertFalse(hash.contains("s3cr3t"));
        assertEquals(64, hash.length());
    }

    @Test
    public void noneAndEmptyPasswordAreTheSameState() {
        // В конфигурации пароль может прийти как null, в системной записи — как null
        // или пустая строка: это одно и то же состояние, иначе запись переписывалась бы кругом.
        assertEquals(ApnPolicy.hashSecret(null), ApnPolicy.hashSecret(""));
    }

    @Test
    public void signatureChangesWhenPasswordChanges() {
        String first = signature("old-password");
        String second = signature("new-password");
        assertNotEquals(first, second);
    }

    @Test
    public void signatureIsStableForEqualValues() {
        assertEquals(signature("same"), signature("same"));
    }

    private static String signature(String password) {
        return ApnPolicy.signature("MTS Internet", "internet.mts.ru", "40103", null,
                ApnPolicy.PORT_UNSET, null, null, ApnPolicy.PORT_UNSET, "mts", password,
                ApnPolicy.AUTH_NONE, ApnPolicy.TYPE_DEFAULT, ApnPolicy.PROTOCOL_IP,
                ApnPolicy.PROTOCOL_IP, 0, true);
    }
}

