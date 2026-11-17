package com.qmdm.dto.artifact;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Ответ на заявку артефакта (B3): одноразовый токен выгрузки и срок его жизни.
 *
 * <p><b>Почему токен, а не подпись.</b> Канал выгрузки бинарный, а HMAC-фильтр контура
 * устройств читает тело как UTF-8-строку — бинарные данные через него не проходят.
 * Поэтому содержимое заливается по этому токену, а он сам: одноразовый, привязан к
 * устройству, ограничен по времени и передаётся на сервер в пути.
 *
 * <p>Токен — <b>секрет момента</b>: он не логируется и не сохраняется в БД (в БД лежит
 * только его SHA-256). Ответ идёт по TLS.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ArtifactDeclareResponse {

    /** Идентификатор записи артефакта (для отчёта о статусе). */
    private Long artifactId;

    /** Одноразовый токен выгрузки. */
    private String uploadToken;

    /** Срок жизни токена (epoch millis) — устройство должно успеть выгрузить. */
    private long expiresAt;

    /** Срок жизни токена в ISO-8601 (для логов устройства; секрета не содержит). */
    private String expiresAtIso;
}
