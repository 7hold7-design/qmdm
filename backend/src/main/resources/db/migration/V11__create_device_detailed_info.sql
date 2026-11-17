CREATE TABLE device_detailed_info (
    id                BIGSERIAL     PRIMARY KEY,
    device_id         VARCHAR(255)  NOT NULL,
    ts                TIMESTAMPTZ   NOT NULL,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),

    -- ===== Device =====
    battery_level     INT,
    battery_charging  VARCHAR(16),
    wifi_enabled      BOOLEAN,
    gps_enabled       BOOLEAN,
    ip                VARCHAR(45),
    keyguard          BOOLEAN,
    ring_volume       INT,
    mobile_data       BOOLEAN,
    bluetooth         BOOLEAN,
    usb_storage       BOOLEAN,
    memory_total      INT,
    memory_available  INT,

    -- ===== Wifi =====
    wifi_rssi         INT,
    wifi_ssid         VARCHAR(64),
    wifi_security     VARCHAR(32),
    wifi_state        VARCHAR(32),
    wifi_ip           VARCHAR(45),
    wifi_tx           BIGINT,
    wifi_rx           BIGINT,

    -- ===== GPS =====
    gps_state         VARCHAR(32),
    gps_provider      VARCHAR(32),
    gps_lat           DOUBLE PRECISION,
    gps_lon           DOUBLE PRECISION,
    gps_alt           DOUBLE PRECISION,
    gps_speed         DOUBLE PRECISION,
    gps_course        DOUBLE PRECISION,

    -- ===== Mobile 1 =====
    mobile_rssi       INT,
    mobile_carrier    VARCHAR(64),
    mobile_number     VARCHAR(32),
    mobile_imsi       VARCHAR(32),
    mobile_data_flag  BOOLEAN,
    mobile_ip         VARCHAR(45),
    mobile_state      VARCHAR(32),
    mobile_sim_state  VARCHAR(16),
    mobile_tx         BIGINT,
    mobile_rx         BIGINT,

    -- ===== Mobile 2 =====
    mobile2_rssi      INT,
    mobile2_carrier   VARCHAR(64),
    mobile2_number    VARCHAR(32),
    mobile2_imsi      VARCHAR(32),
    mobile2_data_flag BOOLEAN,
    mobile2_ip        VARCHAR(45),
    mobile2_state     VARCHAR(32),
    mobile2_sim_state VARCHAR(16),
    mobile2_tx        BIGINT,
    mobile2_rx        BIGINT,

    -- ===== Backup =====
    raw_payload       JSONB
);

CREATE INDEX idx_ddi_device_ts ON device_detailed_info (device_id, ts DESC);
CREATE INDEX idx_ddi_ts        ON device_detailed_info (ts);
