-- Apply ONCE only to the auth v2 schema from before the review hardening.
-- Fresh schemas use auth-schema-mysql.sql; f2a545e upgrades use the two phase scripts.
ALTER TABLE members MODIFY name_key VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL;
ALTER TABLE email_verifications
    ADD failed_attempts INT NOT NULL DEFAULT 0,
    ADD invalidated_at DATETIME(6) NULL;

CREATE TABLE `email_verification_quotas` (
  `email` varchar(254) NOT NULL,
  `window_started_at` datetime(6) DEFAULT NULL,
  `sent_count` int NOT NULL DEFAULT 0,
  PRIMARY KEY (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
