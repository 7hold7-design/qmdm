package com.qmdm.service;

import com.qmdm.model.Device;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.security.DeviceAuthKeyCipher;
import com.qmdm.util.DeviceAuthKeyPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Optional;

/**
 * Per-device ключ подписи контура {@code /rest/**} (ADR-030).
 *
 * <p>Заменяет общий HMAC-секрет парка: уникальный ключ на устройство, который хранится на сервере
 * <b>зашифрованным</b> ({@link DeviceAuthKeyCipher}), выдаётся устройству один раз (в ответе
 * enrollment) и используется для проверки подписи. Ключ выбирается по номеру устройства
 * (в пути запроса или, для {@code /rest/public/sync/info}, из подписанного тела).
 *
 * <p><b>Секреты (§1.2):</b> значения ключа не логируются. В лог — только факты
 * ({@code issued}/{@code rotated}/{@code verified vN}) без значений.
 *
 * <p><b>Почему хранится не только хеш:</b> для проверки подписи сервер обязан посчитать HMAC
 * <b>тем же ключом</b>, что и клиент, — одностороннего SHA-256 для этого недостаточно. Поэтому
 * ключ шифруется обратимо (AES-GCM), а хеш хранится дополнительно (быстрые операции/страховка).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceAuthKeyService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String HMAC_VERSION_LABEL = "device key v";

    private final DeviceRepository deviceRepository;
    private final DeviceAuthKeyCipher cipher;

    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Выдаёт ключ устройству, если его ещё нет. Возвращает <b>сырой</b> ключ (для одноразовой
     * передачи в ответе enrollment) либо {@code null}, если ключ уже есть/шифрование не настроено.
     *
     * <p><b>Вызывается только из контекста с уже загруженной сущностью</b> (enrollment): сохранение
     * делает вызывающий в своей транзакции.
     */
    public String issueIfMissing(Device device) {
        if (device == null) {
            return null;
        }
        if (device.getAuthKeyEnc() != null && !device.getAuthKeyEnc().isBlank()) {
            return null; // ключ уже выдан
        }
        if (!cipher.encryptionConfigured()) {
            // fail-closed: не храним открытый ключ (04 §1.3). Enrollment не ломаем, но устройство
            // останется без ключа → подписанные запросы получат 401, пока контур не настроен.
            log.warn("Per-device auth key not issued: QMDM_AUTH_KEY_ENC_KEY is not configured (fail-closed)");
            return null;
        }
        return assignNewKey(device);
    }

    /**
     * Ротация ключа (панельное действие): всегда новый ключ.
     *
     * @return сырой ключ либо {@code null}, если шифрование не настроено
     */
    @Transactional
    public String rotate(String deviceId) {
        Optional<Device> found = deviceRepository.findByDeviceId(deviceId);
        if (found.isEmpty()) {
            return null;
        }
        if (!cipher.encryptionConfigured()) {
            log.warn("Per-device auth key rotation refused: QMDM_AUTH_KEY_ENC_KEY is not configured");
            return null;
        }
        Device device = found.get();
        String raw = assignNewKey(device);
        deviceRepository.save(device);
        log.info("Per-device auth key rotated for device {} (v{})", deviceId, device.getAuthKeyVersion());
        return raw;
    }

    /** Генерирует и присваивает новый ключ сущности (без сохранения — вызывающий коммитит сам). */
    private String assignNewKey(Device device) {
        String raw = DeviceAuthKeyPolicy.generateKey(secureRandom);
        device.setAuthKeyEnc(cipher.encrypt(raw));
        device.setAuthKeyHash(DeviceAuthKeyPolicy.sha256Hex(raw));
        device.setAuthKeyIssuedAt(LocalDateTime.now());
        device.setAuthKeyVersion((device.getAuthKeyVersion() == null ? 0 : device.getAuthKeyVersion()) + 1);
        return raw;
    }

    /**
     * Проверяет HMAC-подпись запроса per-device ключом устройства.
     *
     * <p>Подпись — HMAC-SHA256 по канонической строке ({@link DeviceAuthKeyPolicy#buildStringToSign}),
     * Base64; сравнение — constant-time. Общий секрет здесь <b>не</b> используется (жёсткий cutover,
     * ADR-030 §2 п.6).
     *
     * @param deviceNumber номер устройства (из пути или подписанного тела)
     * @param signature    {@code X-Signature} (Base64)
     * @param timestamp    {@code X-Timestamp} (epoch ms, строка)
     * @param method       HTTP-метод
     * @param uri          путь без query
     * @param body         тело запроса как есть
     * @return {@code true} — подпись валидна; {@code false} — устройство не найдено, ключа нет,
     *         шифрование не настроено или подпись не совпала
     */
    @Transactional(readOnly = true)
    public boolean verify(String deviceNumber, String signature, String timestamp,
                          String method, String uri, String body) {
        if (deviceNumber == null || deviceNumber.isBlank()
                || signature == null || timestamp == null) {
            return false;
        }
        if (!cipher.encryptionConfigured()) {
            return false;
        }
        Optional<Device> found = deviceRepository.findByDeviceId(deviceNumber);
        if (found.isEmpty()) {
            return false;
        }
        String rawKey = cipher.decrypt(found.get().getAuthKeyEnc());
        if (rawKey == null || rawKey.isEmpty()) {
            return false; // ключ не выдан
        }
        // Клиент импортирует ключ в Keystore из Base64 → HMAC считается СЫРЫМИ байтами ключа.
        // Значит и на сервере нужно декодировать Base64 перед вычислением HMAC (иначе ключ
        // был бы строкой Base64, а не ключом — подписи не совпали бы).
        byte[] keyBytes = decodeKey(rawKey);
        if (keyBytes == null || keyBytes.length == 0) {
            log.warn("Device auth key for {} is malformed (Base64 decode failed)", deviceNumber);
            return false;
        }
        String computed = hmacBase64(keyBytes, DeviceAuthKeyPolicy.buildStringToSign(method, uri, timestamp, body));
        if (computed == null) {
            return false;
        }
        boolean valid = MessageDigest.isEqual(
                computed.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
        if (valid) {
            Integer v = found.get().getAuthKeyVersion();
            log.debug("Signature validated via {} for {} {} {}", HMAC_VERSION_LABEL + (v == null ? 0 : v),
                    method, uri, deviceNumber);
        }
        return valid;
    }

    /** HMAC-SHA256 по строке → Base64 (без переносов). {@code null} при недоступности алгоритма. */
    private String hmacBase64(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
            return Base64.getEncoder().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            log.error("Device auth key HMAC failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /** Декодирует ключ из Base64 (формат выдачи) в сырые байты. {@code null} при неверном формате. */
    private byte[] decodeKey(String base64Key) {
        try {
            return Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

