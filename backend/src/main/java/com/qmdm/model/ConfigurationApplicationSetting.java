package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "configuration_application_settings")
@Data
@NoArgsConstructor
public class ConfigurationApplicationSetting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "configuration_id")
    private Configuration configuration;

    @Column(name = "application_pkg")
    private String packageId;

    @Column(name = "setting_name")
    private String name;

    @Column(name = "setting_type")
    private Integer type;

    @Column(name = "setting_value")
    private String value;

    @Column(name = "readonly")
    private Boolean readonly;

    @Column(name = "last_update")
    private Long lastUpdate;
}
