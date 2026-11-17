package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Отчёт устройства о судьбе артефакта (B3):
 * {@code POST /rest/plugins/devicefiles/artifact/{number}/status}.
 *
 * <p><b>Зачем отдельный вызов.</b> Устройство не может обратиться к панельному {@code ack}
 * (там JWT). Без отчёта команда осталась бы «отправленной» навсегда, и администратор не
 * понял бы, ждать ему или уже поздно.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ArtifactStatusRequest {

    /** Содержимое получено и проверено. */
    public static final String STATUS_READY = "READY";

    /** Получить не удалось (нет доступа, файл исчез, снимок запрещён политикой). */
    public static final String STATUS_FAILED = "FAILED";

    private String status;
    private Long artifactId;

    /** Причина сбоя — без содержимого файла и путей (отображается администратору). */
    private String errorMessage;

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getArtifactId() {
        return artifactId;
    }

    public void setArtifactId(Long artifactId) {
        this.artifactId = artifactId;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}
