package com.qmdm.license;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.license.LicenseStatusDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты загрузки лицензии через панель ({@link LicenseService#storeUploadedLicense}).
 *
 * <p><b>Главная гарантия:</b> битый/чужой файл <b>не сохраняется</b> — иначе админ «сломал»
 * бы действующую лицензию и заблокировал контур. Содержимое проходит полную криптопроверку
 * <b>до</b> записи в {@code app_settings}.
 *
 * <p>Используется лёгкий in-memory двойник репозитория на {@link Proxy} (как в
 * {@code LicenseInstanceIdProviderTest}): self-attach агента Byte Buddy в некоторых средах
 * запрещён, и тест от этого зависеть не должен.
 */
class LicenseServiceUploadTest {

    private static final String INSTANCE_ID = "inst-1";

    private ObjectMapper mapper;
    private KeyPair keyPair;
    private Map<String, AppSetting> store;
    private LicenseProperties props;
    private LicenseService service;

    @BeforeEach
    void setUp() throws Exception {
        mapper = new ObjectMapper();
        keyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();

        props = new LicenseProperties();
        props.setPublicKey(Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded()));

        // Отпечаток установки фиксирован — иначе валидная лицензия «не совпала бы» по привязке.
        store = new HashMap<>();
        seedSetting(LicenseInstanceIdProvider.KEY_INSTANCE_ID, INSTANCE_ID);

        AppSettingRepository repo = fakeRepo(store);
        LicenseCrypto crypto = new LicenseCrypto(props);
        LicenseVerifier verifier = new LicenseVerifier(crypto);
        LicenseInstanceIdProvider idProvider = new LicenseInstanceIdProvider(repo, props);
        service = new LicenseService(props, verifier, crypto, idProvider, repo, fakeDeviceRepo(), mapper);
    }

    private void seedSetting(String key, String value) {
        AppSetting s = new AppSetting();
        s.setKey(key);
        s.setValue(value);
        store.put(key, s);
    }

    /** Подписанный JSON лицензии с заданным отпечатком. */
    private String signedJson(String fingerprint) throws Exception {
        LicenseClaims c = new LicenseClaims();
        c.setLicenseId("LIC-1");
        c.setCustomer("ТОО Ромашка");
        c.setIssuedAt("2026-01-01");
        c.setValidFrom("2020-01-01");
        c.setValidUntil("2999-01-01");
        c.setMaxSubscribers(100);
        c.setFeatures(List.of("remote_control"));
        c.setInstanceFingerprint(fingerprint);

        String canonical = LicenseCanonicalizer.canonicalString(c);
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(keyPair.getPrivate());
        signer.update(canonical.getBytes(StandardCharsets.UTF_8));

        LicenseEnvelope env = new LicenseEnvelope();
        env.setClaims(c);
        env.setSig(Base64.getEncoder().encodeToString(signer.sign()));
        return mapper.writeValueAsString(env);
    }

    @Test
    @DisplayName("Валидную лицензию сохраняем: источник PANEL, состояние VALID")
    void validLicenseStored() throws Exception {
        LicenseStatusDto status = service.storeUploadedLicense(signedJson(INSTANCE_ID));

        assertEquals("VALID", status.getState());
        assertEquals("PANEL", status.getLicenseSource());
        assertTrue(store.containsKey(LicenseService.KEY_CONTENT), "лицензия записана в app_settings");
    }

    @Test
    @DisplayName("Пустое содержимое отклоняется (400)")
    void emptyRejected() {
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.storeUploadedLicense("   ")).getStatusCode().value());
    }

    @Test
    @DisplayName("Битый JSON отклоняется (400) и не сохраняется")
    void malformedJsonRejected() {
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.storeUploadedLicense("{ not json")).getStatusCode().value());
        assertFalse(store.containsKey(LicenseService.KEY_CONTENT));
    }

    @Test
    @DisplayName("Неверная версия формата отклоняется (400)")
    void wrongFormatVersionRejected() throws Exception {
        String raw = signedJson(INSTANCE_ID).replace("\"v\":1", "\"v\":99");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.storeUploadedLicense(raw)).getStatusCode().value());
    }

    @Test
    @DisplayName("Подделка поля ломает подпись → 400 и запись НЕ выполняется (защита действующей лицензии)")
    void tamperedRejectedAndNotStored() throws Exception {
        String raw = signedJson(INSTANCE_ID).replace("\"maxSubscribers\":100", "\"maxSubscribers\":999999");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.storeUploadedLicense(raw)).getStatusCode().value());
        assertFalse(store.containsKey(LicenseService.KEY_CONTENT), "поддельная лицензия не сохранена");
    }

    @Test
    @DisplayName("Лицензия для другой установки отклоняется (400)")
    void fingerprintMismatchRejected() throws Exception {
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.storeUploadedLicense(signedJson("another-instance"))).getStatusCode().value());
        assertFalse(store.containsKey(LicenseService.KEY_CONTENT));
    }

    @Test
    @DisplayName("Превышение размера отклоняется (400)")
    void tooLargeRejected() {
        props.setMaxUploadBytes(1024);
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.storeUploadedLicense("x".repeat(2000))).getStatusCode().value());
    }

    @Test
    @DisplayName("Сброс панельной лицензии возвращает источник к env (NONE) и удаляет запись")
    void clearFallsBackToEnv() throws Exception {
        service.storeUploadedLicense(signedJson(INSTANCE_ID));
        assertTrue(store.containsKey(LicenseService.KEY_CONTENT));

        LicenseStatusDto status = service.clearUploadedLicense();
        assertFalse(store.containsKey(LicenseService.KEY_CONTENT), "запись удалена");
        assertEquals("NONE", status.getLicenseSource());
    }


    /** Двойник {@link AppSettingRepository}: {@code findById}/{@code save}/{@code delete}. */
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
                    case "delete" -> {
                        AppSetting s = (AppSetting) args[0];
                        store.remove(s.getKey());
                        yield null;
                    }
                    case "toString" -> "FakeAppSettingRepository";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> defaultValue(method.getReturnType());
                });
    }

    /** Двойник {@link DeviceRepository}: счёт абонентов = 0 (для этих тестов не важен). */
    private static DeviceRepository fakeDeviceRepo() {
        return (DeviceRepository) Proxy.newProxyInstance(
                DeviceRepository.class.getClassLoader(),
                new Class<?>[]{DeviceRepository.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "toString" -> "FakeDeviceRepository";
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
}

