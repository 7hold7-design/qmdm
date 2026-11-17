package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Ответ на заявку артефакта (B3): одноразовый токен выгрузки.
 *
 * <p><b>Токен — секрет момента.</b> Он не логируется и живёт до {@link #expiresAt}.
 * Повторное {@code declare} выдаёт новый токен — это штатный путь ретрая после сбоя сети.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ArtifactDeclareResponse {

    /** Идентификатор записи артефакта (нужен для отчёта о статусе). */
    private Long artifactId;

    /** Одноразовый токен выгрузки содержимого. */
    private String uploadToken;

    /** Срок жизни токена (epoch millis). */
    private long expiresAt;

    /** Срок жизни токена в ISO-8601 (для логов; секрета не содержит). */
    private String expiresAtIso;

    public Long getArtifactId() {
        return artifactId;
    }

    public void setArtifactId(Long artifactId) {
        this.artifactId = artifactId;
    }

    public String getUploadToken() {
        return uploadToken;
    }

    public void setUploadToken(String uploadToken) {
        this.uploadToken = uploadToken;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(long expiresAt) {
        this.expiresAt = expiresAt;
    }

    public String getExpiresAtIso() {
        return expiresAtIso;
    }

    public void setExpiresAtIso(String expiresAtIso) {
        this.expiresAtIso = expiresAtIso;
    }
}
