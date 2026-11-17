-- psql -X -v ON_ERROR_STOP=1, as the migration owner after migration 02.
-- All fixture data and the test function are rolled back.
BEGIN;
CREATE FUNCTION public.permission_test_future_function() RETURNS integer
LANGUAGE sql AS 'SELECT 1';
SET LOCAL ROLE ascat_app;
DO $$
DECLARE
    v_admin integer;
    v_user integer;
    v_sample integer;
    v_tag integer;
    v_collection integer;
    v_key text;
    v_sql text;
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = current_user
               AND (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)) THEN
        RAISE EXCEPTION 'Runtime login has elevated role attributes';
    END IF;
    IF pg_has_role(current_user, 'ascat_admin', 'MEMBER')
       OR pg_has_role(current_user, 'ascat_user', 'MEMBER') THEN
        RAISE EXCEPTION 'Runtime login must be separate from SQL client roles';
    END IF;
    IF has_function_privilege('ascat_user', 'restore_sample(integer,integer)', 'EXECUTE')
       OR has_function_privilege('ascat_user', 'soft_delete_sample(integer,integer)', 'EXECUTE')
       OR has_function_privilege(current_user, 'permission_test_future_function()', 'EXECUTE') THEN
        RAISE EXCEPTION 'Unexpected function execution privilege';
    END IF;

    INSERT INTO users (username, email, password_hash, role)
    VALUES ('permission_admin', 'permission_admin@example.test', 'test-only', 'admin')
    RETURNING user_id INTO v_admin;
    INSERT INTO users (username, email, password_hash, role)
    VALUES ('permission_user', 'permission_user@example.test', 'test-only', 'user')
    RETURNING user_id INTO v_user;
    INSERT INTO login_events (user_id) VALUES (v_user);
    INSERT INTO samples (owner_id, name, length_seconds, bpm, file_format, storage_key)
    VALUES (v_user, 'Permission test', 1, 120, 'wav', 'permission-test.wav')
    RETURNING sample_id INTO v_sample;
    UPDATE samples SET name = 'Edited', length_seconds = 2, bpm = 130 WHERE sample_id = v_sample;
    INSERT INTO tags (name) VALUES ('permission-test') ON CONFLICT (lower(name)) DO NOTHING;
    SELECT tag_id INTO v_tag FROM tags WHERE name = 'permission-test';
    INSERT INTO sample_tags VALUES (v_sample, v_tag) ON CONFLICT DO NOTHING;
    INSERT INTO collections (owner_id, name) VALUES (v_user, 'Permission test')
    RETURNING collection_id INTO v_collection;
    INSERT INTO collection_samples VALUES (v_collection, v_sample);
    INSERT INTO ratings (user_id, sample_id, rating) VALUES (v_admin, v_sample, 5);
    INSERT INTO downloads (user_id, sample_id) VALUES (v_user, v_sample);
    PERFORM * FROM v_active_catalog;
    PERFORM * FROM v_sample_popularity;
    PERFORM * FROM v_tag_usage;
    PERFORM * FROM v_user_activity;
    PERFORM * FROM v_admin_deleted_samples;
    PERFORM * FROM v_admin_users_overview;
    BEGIN
        PERFORM restore_sample(v_sample, v_user);
        RAISE EXCEPTION 'Non-admin restore was allowed';
    EXCEPTION WHEN SQLSTATE 'A0403' THEN NULL;
    END;
    BEGIN
        PERFORM restore_sample(v_sample, v_admin);
        RAISE EXCEPTION 'Active sample restore was allowed';
    EXCEPTION WHEN SQLSTATE 'A0409' THEN NULL;
    END;
    BEGIN
        PERFORM soft_delete_sample(-1, v_user);
        RAISE EXCEPTION 'Missing sample delete was allowed';
    EXCEPTION WHEN SQLSTATE 'A0404' THEN NULL;
    END;
    PERFORM soft_delete_sample(v_sample, v_user);
    BEGIN
        INSERT INTO ratings (user_id, sample_id, rating) VALUES (v_user, v_sample, 4);
        RAISE EXCEPTION 'Deleted-sample rating guard did not run';
    EXCEPTION WHEN SQLSTATE 'A0409' THEN
        NULL;
    END;
    BEGIN
        INSERT INTO downloads (user_id, sample_id) VALUES (v_user, v_sample);
        RAISE EXCEPTION 'Deleted-sample download guard did not run';
    EXCEPTION WHEN SQLSTATE 'A0409' THEN
        NULL;
    END;
    PERFORM restore_sample(v_sample, v_admin);
    PERFORM soft_delete_sample(v_sample, v_admin);
    DELETE FROM sample_tags WHERE sample_id = v_sample;
    DELETE FROM collection_samples WHERE collection_id = v_collection;
    DELETE FROM collections WHERE collection_id = v_collection;
    DELETE FROM samples WHERE sample_id = v_sample AND is_deleted RETURNING storage_key INTO v_key;
    IF v_key IS DISTINCT FROM 'permission-test.wav' THEN
        RAISE EXCEPTION 'Permanent deletion did not return the storage key';
    END IF;
    UPDATE users SET is_active = false WHERE user_id = v_user;

    FOREACH v_sql IN ARRAY ARRAY[
        'CREATE TABLE public.permission_forbidden (id integer)',
        'CREATE SCHEMA permission_forbidden',
        'ALTER TABLE public.samples ADD COLUMN permission_forbidden integer',
        'TRUNCATE public.downloads',
        'DELETE FROM public.users',
        'UPDATE public.users SET role = ''admin''',
        'UPDATE public.users SET password_hash = ''changed''',
        'UPDATE public.samples SET storage_key = ''changed''',
        'CREATE ROLE permission_forbidden',
        'SELECT public.permission_test_future_function()'
    ] LOOP
        BEGIN
            EXECUTE v_sql;
            RAISE EXCEPTION 'Unexpectedly allowed: %', v_sql;
        EXCEPTION WHEN insufficient_privilege THEN NULL;
        END;
    END LOOP;
END;
$$;
ROLLBACK;
