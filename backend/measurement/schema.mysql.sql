CREATE DATABASE IF NOT EXISTS zhixing_measurement
    CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

USE zhixing_measurement;

CREATE TABLE IF NOT EXISTS accounts (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    nickname VARCHAR(16) NOT NULL,
    email VARCHAR(254) COLLATE utf8mb4_bin NOT NULL,
    password_hash VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_accounts_email (email)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS account_sessions (
    token_hash BINARY(32) NOT NULL,
    account_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    PRIMARY KEY (token_hash),
    KEY idx_account_sessions_expiry (account_id, expires_at),
    CONSTRAINT fk_session_account FOREIGN KEY (account_id)
        REFERENCES accounts (id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS measurement_sessions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id VARCHAR(191) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    request_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    height_cm DECIMAL(5, 2) NOT NULL,
    weight_kg DECIMAL(5, 2) NULL,
    status ENUM('pending', 'processing', 'succeeded', 'rejected', 'failed')
        NOT NULL DEFAULT 'pending',
    model_version VARCHAR(80) NULL,
    error_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    mesh_object_key VARCHAR(512) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_session_user_request (user_id, request_id),
    KEY idx_session_user_history (user_id, created_at DESC, id DESC),
    CONSTRAINT chk_session_height CHECK (height_cm > 0),
    CONSTRAINT chk_session_weight CHECK (weight_kg IS NULL OR weight_kg > 0),
    CONSTRAINT chk_session_success_model CHECK (
        status <> 'succeeded'
        OR (model_version IS NOT NULL AND CHAR_LENGTH(TRIM(model_version)) > 0)
    )
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS measurement_meshes (
    session_id BIGINT UNSIGNED NOT NULL,
    glb MEDIUMBLOB NOT NULL,
    input_hash BINARY(32) NULL,
    PRIMARY KEY (session_id),
    CONSTRAINT fk_mesh_session FOREIGN KEY (session_id)
        REFERENCES measurement_sessions (id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS measurement_values (
    session_id BIGINT UNSIGNED NOT NULL,
    metric_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    value_cm DECIMAL(6, 2) NOT NULL,
    PRIMARY KEY (session_id, metric_code),
    CONSTRAINT fk_value_session FOREIGN KEY (session_id)
        REFERENCES measurement_sessions (id) ON DELETE CASCADE,
    CONSTRAINT chk_value_metric CHECK (CHAR_LENGTH(TRIM(metric_code)) > 0),
    CONSTRAINT chk_value_centimeters CHECK (value_cm > 0)
) ENGINE=InnoDB;
