package com.qmdm.dto.license;

import lombok.Data;

import java.util.List;

/**
 * Статус лицензии для панели (ответ {@code GET /api/license}).
 *
 * <p><b>Секретов нет:</b> отдаются только заказчик, сроки, лимиты и отпечаток установки
 * (последний — не секрет, его передают вендору для выпуска лицензии).
 *
 * <p>Соответствие TS-типу {@code LicenseStatus} в {@code frontend/src/types/index.ts} —
 * слово в слово ({@code 03-api-contracts.md} §5).
 */
@Data
public class LicenseStatusDto {

    /** Настроено ли лицензирование (задан публичный ключ и найден файл/строка лицензии). */
    private boolean configured;

    /** Состояние: {@code VALID|EXPIRING|GRACE|EXPIRED|NOT_STARTED|NO_LICENSE|INVALID|FINGERPRINT_MISMATCH}. */
    private String state;

    /** Блокирует ли лицензия операции прямо сейчас (режим {@code hard} + блокирующее состояние). */
    private boolean blocking;

    /** Заказчик (из лицензии). */
    private String customer;

    /** Идентификатор лицензии. */
    private String licenseId;

    /** Начало срока (ISO {@code yyyy-MM-dd}). */
    private String validFrom;

    /** Окончание срока (ISO {@code yyyy-MM-dd}). */
    private String validUntil;

    /** Дней до окончания срока (может быть отрицательным). */
    private Long daysLeft;

    /** Число абонентов (устройств {@code PENDING}+{@code ACTIVE}). */
    private long used;

    /** Лимит абонентов из лицензии. */
    private Integer limit;

    /** Превышен ли лимит. */
    private boolean overLimit;

    /** Список функций лицензии (задел под тарифы; в v1 не гейтится). */
    private List<String> features;

    /** Отпечаток установки (для выпуска лицензии вендором). */
    private String instanceFingerprint;

    /**
     * Источник лицензии: {@code PANEL} (загружена через панель), {@code FILE} (файл из env),
     * {@code INLINE} (inline-строка из env), {@code NONE} (лицензия не найдена).
     */
    private String licenseSource;

    /** Краткое человекочитаемое пояснение (без секретов). */
    private String message;
}
