-- Brings a database from before the migrations to exactly what a new one is; on a new one nothing
-- changes. Deletes no row.

SET LOCAL lock_timeout = '10s';

-- ddl-auto=update never changed a CHECK it had once made, and validate does not look at them. A role
-- outside this list stops the migration with nothing changed.
ALTER TABLE authorities DROP CONSTRAINT IF EXISTS authorities_role_check;
ALTER TABLE authorities ADD CONSTRAINT authorities_role_check
    CHECK (role IN ('ROLE_USER', 'ROLE_ADMIN', 'ROLE_MODERATOR'));

-- The application writes addresses in lowercase (User.normalizeSchoolMail); a few older accounts have
-- capitals. The version before the migrations compares the letters as they are: after a rollback it
-- would not find those accounts, nor could it open new ones beside them (users_school_mail_key).
-- "C": only A to Z change, whatever the database's locale.
UPDATE users SET school_mail = lower(school_mail COLLATE "C")
WHERE school_mail <> lower(school_mail COLLATE "C");
