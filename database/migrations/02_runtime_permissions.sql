-- Run as the schema owner after 01_views_functions_grants.sql.
-- This is the trusted backend service account, not an individual API user's role.
BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ascat_app') THEN
        CREATE ROLE ascat_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
    END IF;
END;
$$;

REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO ascat_app;

-- PostgreSQL grants function execution to PUBLIC by default. Keep access explicit,
-- including for future functions created by the migration owner.
REVOKE EXECUTE ON FUNCTION restore_sample(integer, integer),
    soft_delete_sample(integer, integer), trg_block_deleted_sample_rating(),
    trg_block_deleted_sample_download() FROM PUBLIC;
ALTER DEFAULT PRIVILEGES REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
GRANT EXECUTE ON FUNCTION restore_sample(integer, integer),
    soft_delete_sample(integer, integer) TO ascat_app;

GRANT SELECT ON users, samples, tags, sample_tags, collections, collection_samples,
    ratings, downloads, login_events TO ascat_app;
GRANT SELECT ON v_active_catalog, v_sample_popularity, v_tag_usage, v_user_activity,
    v_admin_deleted_samples, v_admin_users_overview TO ascat_app;

GRANT INSERT (username, email, password_hash, role) ON users TO ascat_app;
GRANT UPDATE (is_active) ON users TO ascat_app;
GRANT INSERT (owner_id, name, length_seconds, bpm, file_format, storage_key) ON samples TO ascat_app;
-- is_deleted is also needed by the SECURITY INVOKER soft-delete/restore functions.
GRANT UPDATE (name, length_seconds, bpm, is_deleted) ON samples TO ascat_app;
GRANT DELETE ON samples TO ascat_app;
GRANT INSERT (name) ON tags TO ascat_app;
GRANT INSERT, DELETE ON sample_tags, collection_samples TO ascat_app;
GRANT INSERT (owner_id, name) ON collections TO ascat_app;
GRANT DELETE ON collections TO ascat_app;
GRANT INSERT (user_id, sample_id, rating) ON ratings TO ascat_app;
GRANT INSERT (user_id, sample_id) ON downloads TO ascat_app;
GRANT INSERT (user_id) ON login_events TO ascat_app;
GRANT USAGE ON SEQUENCE users_user_id_seq, samples_sample_id_seq, tags_tag_id_seq,
    collections_collection_id_seq, ratings_rating_id_seq, downloads_download_id_seq,
    login_events_login_event_id_seq TO ascat_app;

COMMIT;
