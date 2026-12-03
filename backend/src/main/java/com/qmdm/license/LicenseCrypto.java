package com.qmdm.license;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Криптографические операции лицензирования: проверка подписи Ed25519 публичным ключом вендора.
 *
 * <p><b>Почему проверка, а не подпись.</b> Продукт умеет только <b>проверять</b> лицензии:
 * приватный ключ здесь отсутствует, поэтому выпустить или подделать лицензию нельзя
 * ({@code 04-security-mdm.md} §5). Подпись создаётся офлайн-инструментом вендора
 * ({@code tools/license-issuer}).
 *
 * <p><b>Формат ключа.</b> Принимается либо PEM ({@code -----BEGIN PUBLIC KEY-----},
 * формат X.509 SubjectPublicKeyInfo, как у {@code openssl pkey -pubout}), либо чистый base64
 * того же DER. Приватный ключ сюда попасть не может — он другого формата и в конфигурации
 * продукта не задаётся.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LicenseCrypto {

    /** Алгоритм подписи (Java 15+, supported by Java 21 напрямую). */
    private static final String ALGORITHM = "Ed25519";

    private final LicenseProperties properties;

    /** Разобранный публичный ключ (кэш). */
    private volatile PublicKey publicKey;

    @PostConstruct
    void init() {
        // Ключ может быть задан не сразу (dev). Разбираем при первом использовании и здесь best-effort.
        tryLoad();
    }

    /** Настроен ли публичный ключ (если нет — лицензирование не работает). */
    public boolean isPublicKeyConfigured() {
        if (publicKey == null) {
            tryLoad();
        }
        return publicKey != null;
    }

    /**
     * Проверяет подпись Ed25519.
     *
     * @param data        строка, которая подписывалась (канонические claims)
     * @param base64Signature подпись в Base64
     * @return {@code true}, если подпись верна
     */
    public boolean verifyEd25519(String data, String base64Signature) {
        if (!isPublicKeyConfigured() || data == null || base64Signature == null) {
            return false;
        }
        try {
            byte[] sig = Base64.getDecoder().decode(base64Signature.trim());
            Signature verifier = Signature.getInstance(ALGORITHM);
            verifier.initVerify(publicKey);
            verifier.update(data.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(sig);
        } catch (Exception e) {
            log.warn("license signature verification error: {}", e.getMessage());
            return false;
        }
    }

    private synchronized void tryLoad() {
        if (publicKey != null) {
            return;
        }
        String raw = properties.getPublicKey();
        if (raw == null || raw.isBlank()) {
            return;
        }
        try {
            byte[] der = decodeKey(raw);
            KeyFactory kf = KeyFactory.getInstance(ALGORITHM);
            publicKey = kf.generatePublic(new X509EncodedKeySpec(der));
            log.info("License public key loaded (Ed25519)");
        } catch (Exception e) {
            publicKey = null;
            log.warn("Failed to load license public key: {}", e.getMessage());
        }
    }

    /** Принимает PEM или «голый» base64 от X.509 SPKI. */
    private static byte[] decodeKey(String raw) {
        String value = raw.trim();
        if (value.contains("-----BEGIN")) {
            value = value.replaceAll("-----BEGIN [A-Z ]+-----", "")
                    .replaceAll("-----END [A-Z ]+-----", "")
                    .replaceAll("\\s", "");
        }
        return Base64.getDecoder().decode(value);
    }
}
