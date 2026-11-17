package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "configuration_files")
@Data
@NoArgsConstructor
public class ConfigurationFile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "configuration_id")
    private Configuration configuration;

    private String devicePath;
    private String filePath;
    private String externalUrl;
    private Boolean remove;
    private String checksum;

    @Column(name = "last_update")
    private Long lastUpdate;
}
