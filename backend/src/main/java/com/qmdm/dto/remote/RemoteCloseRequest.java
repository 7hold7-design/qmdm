package com.qmdm.dto.remote;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Отчёт устройства о завершении сессии (G10): {@code POST /rest/remote/close/{number}}.
 *
 * <p><b>Зачем это нужно.</b> Сессия не должна умирать молча. Причина закрытия —
 * обязательная часть контракта: без неё в журнале осталась бы запись {@code ACTIVE},
 * и разобраться, «администратор остановил» или «связь пропала», было бы нельзя, а
 * индикатор в панели «висел» бы на несуществующей сессии.
 */
@Data
public class RemoteCloseRequest {

    /**
     * Причина закрытия. Ограничение набором — намеренное: свободный текст в этой колонке
     * сделал бы фильтрацию и разбор по журналу бессмысленными.
     * {@code USER} — пользователь устройства нажал «Остановить» в уведомлении-индикаторе.
     */
    @Pattern(regexp = "STOP|TTL|HEARTBEAT|ERROR|USER",
            message = "Причина: STOP, TTL, HEARTBEAT, ERROR или USER")
    private String reason;

    /** Сколько кадров успело уйти (агрегат; содержимое кадров не передаётся и не хранится). */
    private Long framesSent;

    /** Описание ошибки, если сессия завершилась сбоем (без секретов и без текста ввода). */
    @Size(max = 512, message = "Сообщение: не более 512 символов")
    private String errorMessage;
}
