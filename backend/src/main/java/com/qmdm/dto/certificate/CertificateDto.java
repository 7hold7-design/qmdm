package com.qmdm.dto.certificate;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Публичный CA-сертификат для панели (G9).
 *
 * <p><b>Содержимое PEM здесь отсутствует намеренно.</b> Панели нужны метаданные (имя, срок
 * действия) для управления; сам PEM читает только устройство через контур {@code /rest/**}.
 * Так исключается лишняя передача сертификата в UI и его случайное логирование.
 */
@Data
public class CertificateDto {

    private Long id;
    private String name;
    private String subject;
    private String issuer;
    private String serial;
    private LocalDateTime notBefore;
    private LocalDateTime notAfter;
    /** SHA-256 содержимого PEM (hex) — для контроля целостности/дедупликации. */
    private String sha256;
    /** Истёк ли срок действия (вычисляется на сервере). */
    private Boolean expired;
    private String createdBy;
    private LocalDateTime createdAt;

    /** Сколько конфигураций используют сертификат (чтобы предупредить при удалении). */
    private Integer usedByConfigurations;
}
