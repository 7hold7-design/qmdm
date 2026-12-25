package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ServerConfigResponse extends ServerResponse {
    private ServerConfig data;

    /**
     * Per-device ключ подписи {@code /rest/**} (ADR-030) — возвращается <b>только</b> когда ключ
     * выдаётся/ротируется (в остальных случаях {@code null}).
     *
     * <p><b>Верхнеуровневое поле, а не часть {@link ServerConfig}:</b> клиент сериализует весь
     * {@code ServerConfig} в JSON настроек ({@code SettingsHelper}) — секрет там оказаться не должен
     * ({@code 04-security-mdm.md} §1.3). Клиент импортирует ключ в Android Keystore и больше не
     * персистит.
     */
    private String authKey;
}
