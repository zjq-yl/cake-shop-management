CREATE TABLE staff_handover (
    id BIGINT NOT NULL AUTO_INCREMENT,
    staff_id BIGINT NOT NULL,
    note VARCHAR(500) NULL,
    checks JSON NOT NULL,
    pending_count INT NOT NULL DEFAULT 0,
    in_progress_count INT NOT NULL DEFAULT 0,
    ready_count INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_staff_handover_created (created_at),
    KEY idx_staff_handover_staff (staff_id, created_at),
    CONSTRAINT fk_staff_handover_user FOREIGN KEY (staff_id) REFERENCES app_user (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
