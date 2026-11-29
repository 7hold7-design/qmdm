package com.qmdm.dto.certificate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Запрос на загрузку публичного CA-сертификата (G9, панель).
 *
 * <p><b>Безопасность.</b> Содержимое ({@code pem}) — недоверенный ввод: сервер обязан
 * разобрать его как X.509 ({@code CertificateFactory}) и отвергнуть всё, что не является
 * валидным сертификатом ({@code 04-security-mdm.md} §2). Приватный ключ здесь не передаётся
 * и не поддерживается: принимается только публичная часть.
 *
 * <p>{@code name} — отображаемое имя; пустое имя заменяется на subject из сертификата.
 */
@Data
public class CertificateUploadRequest {

    @Size(max = 255, message = "name: не более 255 символов")
    private String name;

    /** PEM-содержимое. Ограничение длины — защита от залива: реальный CA много меньше 64 КБ. */
    @NotBlank(message = "pem: содержимое сертификата обязательно")
    @Size(max = 65536, message = "pem: слишком большой сертификат")
    private String pem;
}
