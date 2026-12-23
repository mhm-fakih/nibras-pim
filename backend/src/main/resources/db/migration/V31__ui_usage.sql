-- Web app usage, as running totals: how many clicks each page and each control on it has had.
-- Totals only, no dates (the Usage page shows the breakdown, not a history).
CREATE TABLE ui_usage (
    page    VARCHAR(80)  NOT NULL,
    feature VARCHAR(120) NOT NULL,
    clicks  BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (page, feature)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
