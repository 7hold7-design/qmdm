package com.qmdm.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Запрос «привязать устройство к ICCID» (per-device SIM-блокировка).
 *
 * <p>Значение — полный ICCID или префикс (совпадение по «равно или начинается с»), допускается
 * несколько значений через запятую. Нормализацию (trim, только цифры, длина, дедупликация, лимит
 * числа значений) выполняет {@code DeviceService}: невалидный ввод → {@code 400}.
 * Несовпадение с «привязанной» SIM → экран блокировки на устройстве
 * ({@code .clinerules/01-android-client.md}).
 */
@Data
public class IccidBindingRequest {

    @NotBlank
    @Size(max = 64, message = "ICCID: не более 64 символов")
    private String iccid;
}
