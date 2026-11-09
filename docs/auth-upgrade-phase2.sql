-- Phase 2: run only after phase 1 and a reviewed existing-member mapping.
-- DDL commits implicitly in MySQL. Restore the backup if any step fails.
DROP PROCEDURE IF EXISTS complete_auth_upgrade;
DELIMITER //
CREATE PROCEDURE complete_auth_upgrade()
BEGIN
    IF EXISTS (SELECT 1 FROM members WHERE member_type IS NULL OR name_key IS NULL OR name_key = '') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Existing member type/name mapping is incomplete';
    END IF;
    IF EXISTS (SELECT 1 FROM members GROUP BY member_type, name_key HAVING COUNT(*) > 1) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Resolve normalized names within each member type first';
    END IF;
    IF EXISTS (SELECT 1 FROM members WHERE member_type = 'ARTIST' AND artist_status IS NULL) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review existing artist approval state first';
    END IF;

    ALTER TABLE members
        MODIFY member_type ENUM('ARTIST','FAN') NOT NULL,
        MODIFY name_key VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
        ADD CONSTRAINT uk_members_type_name UNIQUE(member_type, name_key);

    -- This name is from the f2a545e baseline entity. Inspect SHOW INDEX on drifted DBs.
    ALTER TABLE members DROP INDEX uk_members_nickname;
END//
DELIMITER ;
CALL complete_auth_upgrade();
DROP PROCEDURE complete_auth_upgrade;

-- Existing google_subject unique index may have a generated name.
-- Preserve its uniqueness while renaming it to uk_members_google_subject:
-- SHOW INDEX FROM members;
-- ALTER TABLE members RENAME INDEX <actual unique google_subject index> TO uk_members_google_subject;
-- Do not rename/drop an index until its column list and uniqueness are confirmed.
