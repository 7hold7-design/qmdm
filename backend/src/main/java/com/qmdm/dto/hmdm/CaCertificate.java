package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * Сертификат, раздаваемый устройству (G9, контур {@code /rest/**}).
 *
 * <p>Содержит сами данные сертификата: устройство скачивает его, сверяет {@code sha256}
 * с полученным содержимым и только затем устанавливает ({@code installCaCert}).
 * Проверка хеша обязательна — иначе повреждённый или подменённый в канале CA был бы
 * установлен как доверенный.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class CaCertificate {

    /** Имя (для логов на устройстве; секретов не содержит). */
    private String name;

    /** SHA-256 содержимого PEM (hex) — устройство сверяет перед установкой. */
    private String sha256;

    /** Содержимое сертификата в формате PEM. */
    private String pem;
}
