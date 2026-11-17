package com.qmdm.dto.artifact;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Заявка устройства на выгрузку артефакта (B3): {@code POST /rest/artifacts/declare}.
 *
 * <p><b>Данные недоверенные</b> ({@code 04-security-mdm.md} §2): приходят из публичного
 * контура {@code /rest/**}. Поэтому {@code commandId} валидируется как UUID-подобная
 * строка (им попадают в выборку команд), размер проверяется Bean Validation, а
 * {@code sha256} — регуляркой: он обязан быть hex-длиной 64, иначе его нельзя сравнивать.
 *
 * <p>{@code originalName} сервер использует <b>только для отображения</b> — в путь на
 * диске он не попадает (имя объекта генерируется как UUID). Это снимает вопрос
 * path traversal на стороне хранилища.
 */
@Data
public class ArtifactDeclareRequest {

    /** {@code SCREENSHOT} | {@code PULLED_FILE}. */
    @NotBlank(message = "Укажите тип артефакта")
    @Pattern(regexp = "SCREENSHOT|PULLED_FILE", message = "Тип артефакта: SCREENSHOT или PULLED_FILE")
    private String kind;

    /** Имя файла/снимка на устройстве (для отображения; в путь хранилища не попадает). */
    @Size(max = 255, message = "Имя файла: не более 255 символов")
    private String originalName;

    /** MIME-тип содержимого. */
    @Size(max = 128, message = "MIME: не более 128 символов")
    private String mime;

    /** Точный размер содержимого в байтах. */
    private Long sizeBytes;

    /** SHA-256 содержимого (hex, 64 символа) — сервер сверит его при выгрузке. */
    @NotBlank(message = "Укажите SHA-256 содержимого")
    @Pattern(regexp = "[0-9a-fA-F]{64}", message = "SHA-256: 64 hex-символа")
    private String sha256;

    /**
     * Идентификатор <b>уже созданного панелью запроса</b> (тот {@code artifactId}, который
     * сервер положил в параметры команды).
     *
     * <p><b>Зачем.</b> Панель создаёт запись артефакта в статусе {@code PENDING} ещё при
     * отправке команды — чтобы администратор видел «запрос ушёл, ответа нет», а не тишину.
     * Устройство получает в push именно этот {@code artifactId} и обязано сообщить его
     * обратно: иначе {@code declare} создал бы <b>вторую</b> строку, а исходная навсегда
     * осталась бы {@code PENDING} (в списке — вечный «ожидает устройство»).
     *
     * <p><b>Чем это защищено.</b> Запись переиспользуется только если она существует,
     * принадлежит <b>этому</b> устройству (номер берётся из пути, а не из тела) и ещё
     * находится в статусе {@code PENDING}. Чужой клиент не может «присвоить» чужую запись
     * или перезаписать уже полученный артефакт. Поле необязательное: артефакт, не
     * запрошенный из панели, создаётся как раньше.
     */
    private Long artifactId;

    /** Команда, в рамках которой получен артефакт (для трассировки). */
    @Size(max = 64, message = "Идентификатор команды: не более 64 символов")
    private String commandId;
}
