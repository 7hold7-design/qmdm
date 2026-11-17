ALTER TABLE configurations
  ADD COLUMN detailed_info_enabled          BOOLEAN NOT NULL DEFAULT FALSE,
  ADD COLUMN detailed_info_interval_mins    INT     NOT NULL DEFAULT 15,
  ADD COLUMN detailed_info_retention_days   INT     NOT NULL DEFAULT 7;
