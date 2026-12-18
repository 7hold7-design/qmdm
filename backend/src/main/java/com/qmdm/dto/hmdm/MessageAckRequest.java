package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Подтверждение сообщения устройством (контур {@code /rest/**}).
 *
 * <p><b>Зачем отдельный вызов.</b> Публикация в брокер означает «брокер принял», а не «устройство
 * получило»: офлайн-устройство забирает команду опросом (до 15 минут), а если сессия брокера
 * истекла — то только опросом. Поэтому сообщение остаётся {@code PENDING} до подтверждения:
 * {@code DELIVERED} — «показано пользователю», {@code READ} — «пользователь нажал Ознакомлен».
 *
 * <p><b>Секретов нет:</b> идентификаторы команды и рассылки. Текст сообщения в подтверждении
 * не участвует и в логи не попадает.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MessageAckRequest {

    /** {@code commands.id} — пришёл устройству в payload push-сообщения. */
    @NotBlank
    @Size(max = 64)
    private String commandId;

    /** Идентификатор рассылки (для трассировки; состояние команды по нему не меняется). */
    @Size(max = 64)
    private String messageId;

    /** {@code DELIVERED} — показано; {@code READ} — подтверждено пользователем. */
    @NotBlank
    @Pattern(regexp = "DELIVERED|READ")
    private String status;
}
