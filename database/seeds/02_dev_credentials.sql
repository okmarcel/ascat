-- Development login fixtures.
-- 01_sample_data.sql stores Argon2id hashes of random, discarded passwords, so demo
-- accounts cannot be authenticated by the backend, which hashes passwords with BCrypt.
-- This script replaces those hashes with BCrypt hashes of known development
-- passwords so the API can be exercised end to end.
--
-- Run after 01_sample_data.sql:
--   docker compose exec -T postgres \
--     psql -X -v ON_ERROR_STOP=1 -U ascat -d ascat \
--     < database/seeds/02_dev_credentials.sql
--
-- Development credentials (NOT for production):
--   admin_demo      -> admin_dev_pass   (role admin)
--   mira            -> ascat_dev_pass
--   leon            -> ascat_dev_pass
--   nina            -> ascat_dev_pass
--   archived_user   -> ascat_dev_pass   (account stays deactivated)
BEGIN;

UPDATE users SET password_hash = '$2a$12$mKAqTN0Kcrbhw8whBaRS3ur/.Ew/OfqkH2BfIVempG5TKvP/1J8NW'
WHERE username = 'admin_demo';

UPDATE users SET password_hash = '$2a$12$9oSvZtQNmx8rG90w57wVtunMHjg.wjQ83hx16jIJL2IdjEvFzk9l2'
WHERE username IN ('mira', 'leon', 'nina', 'archived_user');

COMMIT;
