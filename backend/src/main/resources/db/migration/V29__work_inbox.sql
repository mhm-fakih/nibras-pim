-- Work inbox: free-text captures of new work, kept verbatim and triaged later — linked to an
-- existing task or goal, promoted to a new one, split, parked or dropped (docs/dev/work-inbox.md).
-- A capture is never deleted; one that became a record stays as the record of where it came from.
CREATE TABLE IF NOT EXISTS capture (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    version       BIGINT       NOT NULL DEFAULT 0,
    date_created  DATETIME     NOT NULL,
    last_updated  DATETIME     NOT NULL,
    deleted_on    DATETIME     NULL,
    text          LONGTEXT     NOT NULL,
    source        VARCHAR(32)  NULL,
    -- raw | linked | promoted | split | parked | dropped
    state         VARCHAR(16)  NOT NULL DEFAULT 'raw',
    -- set when linked to a goal and not (yet) a task: an "unsorted" card in that goal's row
    goal_id       BIGINT       NULL,
    -- the capture this one was split from
    parent_id     BIGINT       NULL,
    created_by    VARCHAR(100) NULL,
    PRIMARY KEY (id),
    KEY ix_capture_state (state, date_created),
    KEY ix_capture_goal (goal_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- What a capture became or was attached to: kind 'linked' (added to an existing record) or
-- 'created' (a record made from it). module is the app module key: tasks, goals.
CREATE TABLE IF NOT EXISTS capture_link (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    capture_id   BIGINT      NOT NULL,
    module       VARCHAR(32) NOT NULL,
    record_id    BIGINT      NOT NULL,
    kind         VARCHAR(16) NOT NULL,
    date_created DATETIME    NOT NULL,
    PRIMARY KEY (id),
    KEY ix_capture_link_capture (capture_id),
    KEY ix_capture_link_record (module, record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
