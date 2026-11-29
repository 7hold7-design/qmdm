package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Привязка публичного CA-сертификата к конфигурации (G9, M2M).
 *
 * <p>Смоделирована сущностью (а не только таблицей связи), чтобы привязки можно было
 * читать/заменять так же, как приложения ({@link ConfigurationApplication}): полная
 * замена набора при сохранении конфигурации.
 */
@Entity
@Table(name = "configuration_certificates")
@Data
@NoArgsConstructor
public class ConfigurationCertificate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "configuration_id", nullable = false, length = 255)
    private String configurationId;

    @Column(name = "certificate_id", nullable = false)
    private Long certificateId;
}
