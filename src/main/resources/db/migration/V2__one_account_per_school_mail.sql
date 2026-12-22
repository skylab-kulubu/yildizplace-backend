-- One account per school address, in any letter case: with it, two first logins at the same moment
-- end in one account on any number of copies of the application (UserDao.createIfAbsent).

-- Behind a long query this would hold up every write to users; the next start tries again.
SET LOCAL lock_timeout = '10s';

-- Accounts are never merged or deleted here: which of the two keeps the pixels and the ban is for
-- a person to decide. Until then this version does not start and nothing has changed.
DO $$
DECLARE
    repeated bigint;
BEGIN
    SELECT count(*) INTO repeated
    FROM (SELECT 1 FROM users WHERE school_mail IS NOT NULL GROUP BY lower(school_mail) HAVING count(*) > 1) addresses;
    IF repeated > 0 THEN
        RAISE EXCEPTION 'users: % school addresses have more than one account; leave one account for each, then start again (README, Veritabanı şeması)', repeated;
    END IF;
END $$;

CREATE UNIQUE INDEX users_school_mail_key ON users (lower(school_mail));
