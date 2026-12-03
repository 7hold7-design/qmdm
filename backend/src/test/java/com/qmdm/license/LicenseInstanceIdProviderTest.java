package com.qmdm.license;

import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты идентификатора установки (привязка лицензии): генерация, стабильность, приоритет файла.
 *
 * <p>Используется лёгкий in-memory двойник репозитория на {@link Proxy} вместо Mockito:
 * self-attach агента Byte Buddy в некоторых средах запрещён, а тест от этого зависеть не должен.
 */
class LicenseInstanceIdProviderTest {

    /** Двойник {@link AppSettingRepository}: поддерживает только {@code findById}/{@code save}. */
    private static AppSettingRepository fakeRepo(Map<String, AppSetting> store) {
        return (AppSettingRepository) Proxy.newProxyInstance(
                AppSettingRepository.class.getClassLoader(),
                new Class<?>[]{AppSettingRepository.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "findById" -> Optional.ofNullable(store.get((String) args[0]));
                    case "save" -> {
                        AppSetting s = (AppSetting) args[0];
                        store.put(s.getKey(), s);
                        yield s;
                    }
                    case "toString" -> "FakeAppSettingRepository";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> defaultValue(method.getReturnType());
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0d;
        }
        return 0;
    }

    @Test
    @DisplayName("При отсутствии значения — генерируется UUID и зеркалируется в файл")
    void generatesAndPersists(@TempDir Path dir) throws Exception {
        Map<String, AppSetting> store = new HashMap<>();
        LicenseProperties props = new LicenseProperties();
        Path file = dir.resolve("instance.id");
        props.setInstanceFile(file.toString());
        LicenseInstanceIdProvider provider = new LicenseInstanceIdProvider(fakeRepo(store), props);

        String id = provider.getInstanceId();
        assertNotNull(id);
        assertFalse(id.isBlank());
        assertEquals(id, provider.getInstanceId(), "идентификатор стабилен");
        assertTrue(Files.exists(file), "файл-зеркало создан");
        assertEquals(id, Files.readString(file).trim());
        assertEquals(id, store.get(LicenseInstanceIdProvider.KEY_INSTANCE_ID).getValue());
    }

    @Test
    @DisplayName("Файл имеет приоритет над БД (переживает восстановление БД)")
    void fileTakesPrecedenceOverDb(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("instance.id");
        Files.writeString(file, "from-file");
        Map<String, AppSetting> store = new HashMap<>();
        AppSetting dbValue = new AppSetting();
        dbValue.setKey(LicenseInstanceIdProvider.KEY_INSTANCE_ID);
        dbValue.setValue("from-db");
        store.put(dbValue.getKey(), dbValue);
        LicenseProperties props = new LicenseProperties();
        props.setInstanceFile(file.toString());

        LicenseInstanceIdProvider provider = new LicenseInstanceIdProvider(fakeRepo(store), props);
        assertEquals("from-file", provider.getInstanceId());
    }

    @Test
    @DisplayName("Без файла значение берётся из БД")
    void dbUsedWhenNoFile() {
        Map<String, AppSetting> store = new HashMap<>();
        AppSetting dbValue = new AppSetting();
        dbValue.setKey(LicenseInstanceIdProvider.KEY_INSTANCE_ID);
        dbValue.setValue("from-db");
        store.put(dbValue.getKey(), dbValue);
        LicenseProperties props = new LicenseProperties();

        LicenseInstanceIdProvider provider = new LicenseInstanceIdProvider(fakeRepo(store), props);
        assertEquals("from-db", provider.getInstanceId());
    }
}
