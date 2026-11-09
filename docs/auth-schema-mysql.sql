-- Auth entity schema, exported from isolated MySQL 8.0.42 after integration tests.
-- Fresh empty schema only. Existing databases: read auth-implementation.md first.
-- Published terms are deliberately not seeded.

CREATE TABLE `auth_sessions` (
  `member_id` bigint NOT NULL,
  `revoked_at` datetime(6) DEFAULT NULL,
  `id` varchar(36) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_auth_session_member` (`member_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `email_verifications` (
  `failed_attempts` int NOT NULL DEFAULT 0,
  `invalidated_at` datetime(6) DEFAULT NULL,
  `consumed_at` datetime(6) DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `updated_at` datetime(6) NOT NULL,
  `verified_at` datetime(6) DEFAULT NULL,
  `proof_hash` varchar(64) DEFAULT NULL,
  `email` varchar(254) NOT NULL,
  `code_hash` varchar(255) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_email_verifications_email` (`email`)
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

CREATE TABLE `members` (
  `country_code` varchar(2) DEFAULT NULL,
  `email_verified` bit(1) NOT NULL,
  `login_failures` int NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `login_locked_until` datetime(6) DEFAULT NULL,
  `password_reset_sent_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) NOT NULL,
  `preferred_language` varchar(10) DEFAULT NULL,
  `name_key` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `nickname` varchar(30) NOT NULL,
  `email` varchar(254) NOT NULL,
  `google_subject` varchar(255) DEFAULT NULL,
  `password` varchar(255) DEFAULT NULL,
  `age_group` enum('AGE_14_19','FIFTY_PLUS','FORTIES','THIRTIES','TWENTIES') DEFAULT NULL,
  `artist_status` enum('APPROVED','NOT_SUBMITTED','PENDING','REJECTED') DEFAULT NULL,
  `member_type` enum('ARTIST','FAN') NOT NULL,
  `role` enum('ADMIN','USER') NOT NULL,
  `status` enum('ACTIVE','SUSPENDED','WITHDRAWN') NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_members_email` (`email`),
  UNIQUE KEY `uk_members_type_name` (`member_type`,`name_key`),
  UNIQUE KEY `uk_members_google_subject` (`google_subject`),
  KEY `idx_members_email` (`email`),
  KEY `idx_members_nickname` (`nickname`)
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
