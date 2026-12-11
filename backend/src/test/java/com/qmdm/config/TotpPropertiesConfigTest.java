package com.qmdm.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Страж конфигурации второго фактора: свойства обязаны лежать под {@code qmdm.security.totp}.
 *
 * <p><b>Зачем.</b> Инцидент 2026-12-11: блок {@code totp:} был объявлен прямо под {@code qmdm:}
 * (то есть {@code qmdm.totp.enc-key}), тогда как {@code TotpSecretCipher} читает
 * {@code qmdm.security.totp.enc-key}. Ключ приходил пустым → {@code encryptionConfigured()}
 * возвращал {@code false} → принудительный онбординг {@code ROLE_ADMIN} не срабатывал,
 * и вход проходил без второго фактора (симптом «изолированный экран не появляется»).
 * Такое смещение уровня YAML компилятор и типовые тесты не видят — поэтому проверяем разбором.
 */
class TotpPropertiesConfigTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yaml() throws Exception {
        try (InputStream in = TotpPropertiesConfigTest.class.getResourceAsStream("/application.yml")) {
            assertNotNull(in, "application.yml обязан быть в classpath");
            return new Yaml().load(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("qmdm.security.totp.* объявлены под security (иначе ключ шифрования не подхватывается)")
    @SuppressWarnings("unchecked")
    void totpPropertiesAreUnderSecurity() throws Exception {
        Map<String, Object> root = yaml();
        Map<String, Object> qmdm = (Map<String, Object>) root.get("qmdm");
        assertNotNull(qmdm, "в application.yml обязан быть корневой блок qmdm");

        Map<String, Object> security = (Map<String, Object>) qmdm.get("security");
        assertNotNull(security, "в application.yml обязан быть блок qmdm.security");

        Map<String, Object> totp = (Map<String, Object>) security.get("totp");
        assertNotNull(totp, "totp обязан быть ВНУТРИ qmdm.security (дефект 2026-12-11: блок лежал "
                + "на уровне qmdm, и TotpSecretCipher видел пустой ключ)");
        assertNotNull(totp.get("enc-key"), "qmdm.security.totp.enc-key обязателен");
        assertNotNull(totp.get("challenge-ttl-ms"), "TTL challenge обязан быть настроен");
        assertNotNull(totp.get("setup-ttl-ms"), "TTL setup-токена обязан быть настроен");
        assertEquals("${QMDM_TOTP_ENC_KEY:}", totp.get("enc-key"),
                "ключ обязан браться из окружения контура (QMDM_TOTP_ENC_KEY)");

        assertNull(qmdm.get("totp"), "блок totp не должен лежать прямо под qmdm (несвязанное свойство)");
    }
}
