-- f2a545e schema -> auth v2, phase 1. Stop API writes and back up first.
-- Run ONCE on a restored staging database before production.
-- Keep existing names and passwords intact. Never infer age or historical agreements.
ALTER TABLE members
    MODIFY password VARCHAR(255) NULL,
    ADD member_type ENUM('ARTIST','FAN') NULL,
    ADD artist_status ENUM('APPROVED','NOT_SUBMITTED','PENDING','REJECTED') NULL,
    ADD age_group ENUM('AGE_14_19','FIFTY_PLUS','FORTIES','THIRTIES','TWENTIES') NULL,
    ADD name_key VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL,
    ADD login_failures INT NOT NULL DEFAULT 0,
    ADD login_locked_until DATETIME(6) NULL,
    ADD password_reset_sent_at DATETIME(6) NULL;

ALTER TABLE email_verifications
    MODIFY code_hash VARCHAR(255) NOT NULL,
    ADD failed_attempts INT NOT NULL DEFAULT 0,
    ADD invalidated_at DATETIME(6) NULL,
    ADD proof_hash VARCHAR(64) NULL;

CREATE TABLE `auth_sessions` (
  `member_id` bigint NOT NULL,
  `revoked_at` datetime(6) DEFAULT NULL,
  `id` varchar(36) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_auth_session_member` (`member_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `google_signup_tokens` (
  `expires_at` datetime(6) NOT NULL,
  `invalidated_at` datetime(6) DEFAULT NULL,
  `token_hash` varchar(64) NOT NULL,
  `email` varchar(254) NOT NULL,
  `subject` varchar(255) NOT NULL,
  PRIMARY KEY (`token_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `member_agreements` (
  `agreed` bit(1) NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `member_id` bigint NOT NULL,
  `recorded_at` datetime(6) NOT NULL,
  `terms_id` varchar(30) NOT NULL,
  `accepted_version` varchar(100) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_member_agreement` (`member_id`,`terms_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `password_reset_tokens` (
  `consumed_at` datetime(6) DEFAULT NULL,
  `expires_at` datetime(6) NOT NULL,
  `invalidated_at` datetime(6) DEFAULT NULL,
  `member_id` bigint NOT NULL,
  `token_hash` varchar(64) NOT NULL,
  PRIMARY KEY (`token_hash`),
  KEY `idx_password_reset_member` (`member_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `published_terms` (
  `can_view` bit(1) NOT NULL,
  `required` bit(1) NOT NULL,
  `terms_id` varchar(30) NOT NULL,
  `published_version` varchar(100) NOT NULL,
  `title` varchar(255) NOT NULL,
  `content` longtext,
  PRIMARY KEY (`terms_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `refresh_tokens` (
  `consumed_at` datetime(6) DEFAULT NULL,
  `expires_at` datetime(6) NOT NULL,
  `member_id` bigint NOT NULL,
  `session_id` varchar(36) NOT NULL,
  `token_hash` varchar(64) NOT NULL,
  PRIMARY KEY (`token_hash`),
  KEY `idx_refresh_session` (`session_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `rejoin_restrictions` (
  `restricted_until` datetime(6) NOT NULL,
  `fingerprint` varchar(64) NOT NULL,
  PRIMARY KEY (`fingerprint`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `email_verification_quotas` (
  `email` varchar(254) NOT NULL,
  `window_started_at` datetime(6) DEFAULT NULL,
  `sent_count` int NOT NULL DEFAULT 0,
  PRIMARY KEY (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- STOP. Review every existing member's type and NFC/lowercase comparison key.
-- Fill member_type/name_key from the reviewed mapping without truncating nickname.
-- No fabricated age group, artist approval, or agreement records.
-- Then run auth-upgrade-phase2.sql.
