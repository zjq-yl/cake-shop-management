CREATE TABLE app_user (
    id BIGINT NOT NULL AUTO_INCREMENT,
    phone VARCHAR(11) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    nickname VARCHAR(40) NOT NULL,
    session_version INT NOT NULL DEFAULT 0,
    role VARCHAR(16) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    pickup_name VARCHAR(40) NULL,
    pickup_phone VARCHAR(11) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_user_phone (phone),
    KEY idx_app_user_role_enabled (role, enabled),
    CONSTRAINT chk_app_user_role CHECK (role IN ('CUSTOMER', 'STAFF', 'ADMIN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE category (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(40) NOT NULL,
    sort_no INT NOT NULL DEFAULT 0,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_category_name (name),
    KEY idx_category_enabled_sort (enabled, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE cake (
    id BIGINT NOT NULL AUTO_INCREMENT,
    category_id BIGINT NOT NULL,
    name VARCHAR(80) NOT NULL,
    description TEXT NULL,
    tags VARCHAR(200) NULL,
    sort_no INT NOT NULL DEFAULT 0,
    on_sale TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_cake_catalog (category_id, on_sale, sort_no),
    CONSTRAINT fk_cake_category FOREIGN KEY (category_id) REFERENCES category (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE cake_image (
    id BIGINT NOT NULL AUTO_INCREMENT,
    cake_id BIGINT NOT NULL,
    url VARCHAR(512) NOT NULL,
    sort_no INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cake_image_sort (cake_id, sort_no),
    CONSTRAINT fk_cake_image_cake FOREIGN KEY (cake_id) REFERENCES cake (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE cake_option (
    id BIGINT NOT NULL AUTO_INCREMENT,
    cake_id BIGINT NOT NULL,
    kind VARCHAR(12) NOT NULL,
    name VARCHAR(40) NOT NULL,
    price DECIMAL(10,2) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    sort_no INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cake_option (cake_id, kind, name),
    KEY idx_cake_option_enabled (cake_id, enabled, kind, sort_no),
    CONSTRAINT chk_cake_option_kind CHECK (kind IN ('SIZE', 'FLAVOR', 'EXTRA')),
    CONSTRAINT chk_cake_option_price CHECK (price >= 0),
    CONSTRAINT fk_cake_option_cake FOREIGN KEY (cake_id) REFERENCES cake (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE booking_day (
    id BIGINT NOT NULL AUTO_INCREMENT,
    biz_date DATE NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_booking_day_date (biz_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE pickup_slot (
    id BIGINT NOT NULL AUTO_INCREMENT,
    day_id BIGINT NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    capacity INT NOT NULL,
    used_count INT NOT NULL DEFAULT 0,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pickup_slot_start (day_id, start_time),
    KEY idx_pickup_slot_open (day_id, enabled, start_time),
    CONSTRAINT chk_pickup_slot_capacity CHECK (capacity > 0 AND used_count >= 0 AND used_count <= capacity),
    CONSTRAINT chk_pickup_slot_time CHECK (end_time > start_time),
    CONSTRAINT fk_pickup_slot_day FOREIGN KEY (day_id) REFERENCES booking_day (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE cake_order (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_no VARCHAR(32) NOT NULL,
    customer_id BIGINT NOT NULL,
    cake_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    cake_name VARCHAR(80) NOT NULL,
    cover_url VARCHAR(512) NULL,
    slot_id BIGINT NOT NULL,
    pickup_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    contact VARCHAR(40) NOT NULL,
    phone VARCHAR(11) NOT NULL,
    greeting VARCHAR(20) NULL,
    note VARCHAR(200) NULL,
    amount DECIMAL(10,2) NOT NULL,
    status VARCHAR(24) NOT NULL,
    pay_status VARCHAR(24) NOT NULL DEFAULT 'UNPAID',
    expires_at DATETIME NULL,
    maker_id BIGINT NULL,
    started_at DATETIME NULL,
    ready_at DATETIME NULL,
    completed_at DATETIME NULL,
    cancel_reason VARCHAR(200) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cake_order_no (order_no),
    KEY idx_order_customer_created (customer_id, created_at),
    KEY idx_order_slot_status (slot_id, status),
    KEY idx_order_status_expires (status, expires_at),
    KEY idx_order_status_completed (status, completed_at),
    KEY idx_order_pickup_date_time (pickup_date, start_time),
    CONSTRAINT chk_cake_order_amount CHECK (amount >= 0),
    CONSTRAINT fk_order_customer FOREIGN KEY (customer_id) REFERENCES app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_cake FOREIGN KEY (cake_id) REFERENCES cake (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_category FOREIGN KEY (category_id) REFERENCES category (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_slot FOREIGN KEY (slot_id) REFERENCES pickup_slot (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_maker FOREIGN KEY (maker_id) REFERENCES app_user (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE order_option (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    option_id BIGINT NOT NULL,
    kind VARCHAR(12) NOT NULL,
    name VARCHAR(40) NOT NULL,
    price DECIMAL(10,2) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_option (order_id, option_id),
    CONSTRAINT fk_order_option_order FOREIGN KEY (order_id) REFERENCES cake_order (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_option_option FOREIGN KEY (option_id) REFERENCES cake_option (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE payment_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    trade_no VARCHAR(40) NOT NULL,
    action VARCHAR(16) NOT NULL,
    amount DECIMAL(10,2) NOT NULL,
    result VARCHAR(16) NOT NULL,
    success_key VARCHAR(60) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_payment_trade_no (trade_no),
    UNIQUE KEY uk_payment_success_key (success_key),
    KEY idx_payment_order_created (order_id, created_at),
    CONSTRAINT chk_payment_action CHECK (action IN ('PAY', 'REFUND')),
    CONSTRAINT chk_payment_result CHECK (result IN ('SUCCESS', 'FAILED')),
    CONSTRAINT fk_payment_order FOREIGN KEY (order_id) REFERENCES cake_order (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE order_event (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    actor_id BIGINT NULL,
    action VARCHAR(32) NOT NULL,
    from_status VARCHAR(24) NULL,
    to_status VARCHAR(24) NOT NULL,
    remark VARCHAR(300) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order_event_timeline (order_id, created_at, id),
    CONSTRAINT fk_order_event_order FOREIGN KEY (order_id) REFERENCES cake_order (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_event_actor FOREIGN KEY (actor_id) REFERENCES app_user (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE pickup_token (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    code_cipher VARBINARY(256) NOT NULL,
    used_at DATETIME NULL,
    verified_by BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pickup_token_order (order_id),
    CONSTRAINT fk_pickup_token_order FOREIGN KEY (order_id) REFERENCES cake_order (id) ON DELETE RESTRICT,
    CONSTRAINT fk_pickup_token_verifier FOREIGN KEY (verified_by) REFERENCES app_user (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE review (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    score TINYINT NOT NULL,
    content VARCHAR(300) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_review_order (order_id),
    CONSTRAINT chk_review_score CHECK (score BETWEEN 1 AND 5),
    CONSTRAINT fk_review_order FOREIGN KEY (order_id) REFERENCES cake_order (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE request_key (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    action VARCHAR(32) NOT NULL,
    request_no VARCHAR(64) NOT NULL,
    body_hash CHAR(64) NOT NULL,
    order_id BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_request_key_user_action (user_id, action, request_no),
    CONSTRAINT fk_request_key_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE RESTRICT,
    CONSTRAINT fk_request_key_order FOREIGN KEY (order_id) REFERENCES cake_order (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notice (
    id BIGINT NOT NULL AUTO_INCREMENT,
    title VARCHAR(80) NOT NULL,
    content TEXT NOT NULL,
    start_at DATETIME NOT NULL,
    end_at DATETIME NOT NULL,
    pinned TINYINT(1) NOT NULL DEFAULT 0,
    published TINYINT(1) NOT NULL DEFAULT 0,
    author_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_notice_publication (published, start_at, end_at, pinned),
    CONSTRAINT chk_notice_schedule CHECK (end_at > start_at),
    CONSTRAINT fk_notice_author FOREIGN KEY (author_id) REFERENCES app_user (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE admin_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_id BIGINT NOT NULL,
    module VARCHAR(32) NOT NULL,
    action VARCHAR(32) NOT NULL,
    target_id BIGINT NULL,
    before_data JSON NULL,
    after_data JSON NULL,
    result VARCHAR(16) NOT NULL,
    reason VARCHAR(200) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_admin_log_target (module, target_id, created_at),
    KEY idx_admin_log_actor (actor_id, created_at),
    CONSTRAINT chk_admin_log_result CHECK (result IN ('SUCCESS', 'FAILED')),
    CONSTRAINT fk_admin_log_actor FOREIGN KEY (actor_id) REFERENCES app_user (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO category (name, sort_no, enabled) VALUES
    ('水果蛋糕', 10, 1),
    ('巧克力蛋糕', 20, 1),
    ('慕斯蛋糕', 30, 1),
    ('奶油蛋糕', 40, 1);
