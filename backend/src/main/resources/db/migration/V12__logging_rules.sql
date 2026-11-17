CREATE TABLE logging_rules (
    id               BIGSERIAL      PRIMARY KEY,
    configuration_id VARCHAR(255)   NOT NULL,
    name             VARCHAR(128)   NOT NULL,
    active           BOOLEAN        NOT NULL DEFAULT TRUE,
    log_level        INTEGER        NOT NULL DEFAULT 3,
    filter           TEXT,
    package_id       VARCHAR(255),
    created_at       TIMESTAMP(6),
    updated_at       TIMESTAMP(6),
    CONSTRAINT fk_logging_rules_configuration
        FOREIGN KEY (configuration_id) REFERENCES configurations(id) ON DELETE CASCADE
);

CREATE INDEX idx_logging_rules_configuration_id ON logging_rules(configuration_id);
CREATE INDEX idx_logging_rules_config_active     ON logging_rules(configuration_id, active);
