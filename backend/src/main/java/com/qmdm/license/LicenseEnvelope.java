package com.qmdm.license;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * Конверт лицензии: версия формата, claims и подпись.
 *
 * <pre>
 * { "v": 1, "claims": { … }, "sig": "&lt;base64 Ed25519(canonicalString(claims))&gt;" }
 * </pre>
 *
 * <p>{@code v} описывает формат конверта и проверяется отдельно: verifier поддерживает
 * только {@link #FORMAT_VERSION}. Подпись считается по каноническому представлению
 * {@link LicenseClaims} (не по всему конверту) — так формат конверта может эволюционировать,
 * не ломая проверку.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class LicenseEnvelope {

    /** Поддерживаемая версия формата конверта. */
    public static final int FORMAT_VERSION = 1;

    /** Версия формата. */
    private int v = FORMAT_VERSION;

    /** Подписываемая полезная нагрузка. */
    private LicenseClaims claims;

    /** Подпись Ed25519 по канонической строке claims, кодировка Base64. */
    private String sig;
}
