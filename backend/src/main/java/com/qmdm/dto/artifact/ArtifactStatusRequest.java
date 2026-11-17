package com.qmdm.dto.artifact;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Отчёт устройства о судьбе артефакта (B3):
 * {@code POST /rest/plugins/devicefiles/artifact/{number}/status}.
 *
 * <p><b>Зачем отдельный эндпоинт.</b> Устройство не может вызвать
 * {@code POST /api/devices/{deviceId}/commands/{commandId}/ack}: панельный контур требует
 * JWT, которого у клиента нет. Без этого отчёта команда осталась бы в статусе
 * {@code SENT} навсегда, и администратор не понял бы, ждать ему или уже поздно.
 *
 * <p>Данные недоверенные: {@code status} ограничен известным набором, {@code artifactId}
 * проверяется на принадлежность этому устройству (иначе чужой клиент мог бы «закрыть»
 * чужую запись).
 */
@Data
public class ArtifactStatusRequest {

    /** {@code READY} | {@code FAILED}. */
    @NotBlank(message = "Укажите статус артефакта")
    @Size(max = 16, message = "Статус: не более 16 символов")
    private String status;

    /** Идентификатор записи артефакта, полученный в ответ на declare. */
    private Long artifactId;

    /** Причина сбоя (отображается администратору; без содержимого файла и путей). */
    @Size(max = 512, message = "Сообщение об ошибке: не более 512 символов")
    private String errorMessage;
}
