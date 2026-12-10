package com.qmdm.license;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Конфигурация лицензирования ({@code qmdm.license.*}).
 *
 * <p><b>Модель — офлайн.</b> Лицензия — подписанный файл, проверяемый встроенным публичным
 * ключом; никаких сетевых запросов к серверу вендора. Публичный ключ — не секрет, он может
 * лежать в конфигурации; приватный ключ в продукт не попадает никогда
 * ({@code 04-security-mdm.md} §4).
 */
@Data
@Component
@ConfigurationProperties(prefix = "qmdm.license")
public class LicenseProperties {

    /** Путь к файлу лицензии (JSON). Основной источник; напр. {@code /app/license/license.json}. */
    private String file = "";

    /** Inline-лицензия: base64 от содержимого JSON-файла (для контейнеров без volume). */
    private String inline = "";

    /** Публичный ключ Ed25519 (PEM или base64 от X.509 SPKI). Пусто — лицензирование не настроено. */
    private String publicKey = "";

    /**
     * Путь к файлу-отпечатку установки ({@code instance.id}). Нужен, чтобы привязка лицензии
     * переживала восстановление БД. Пусто — файл не используется (только БД).
     */
    private String instanceFile = "";

    /** Режим применения: {@code hard} — блокировать операции, {@code soft} — только предупреждать. */
    private String enforcement = "hard";

    /** Льготный период после {@code validUntil} (дни): система работает, но с предупреждением. */
    private int graceDays = 7;

    /** За сколько дней до {@code validUntil} показывать состояние «истекает». */
    private int expiringDays = 30;

    /** Период повторной проверки подписи (мс). */
    private long recheckIntervalMs = 3_600_000L;

    /**
     * Максимальный размер файла лицензии, принимаемого через панель (байты).
     * Лицензия — небольшой JSON (единицы КБ); лимит защищает от «залива» хранилища.
     */
    private long maxUploadBytes = 262_144L;

    /** Режим строгого применения (hard). */
    public boolean isHardEnforcement() {
        return enforcement == null || !"soft".equalsIgnoreCase(enforcement.trim());
    }
}
