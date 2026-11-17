-- Serialize catalog writes against archival/deletion and expose stable SQLSTATEs.
BEGIN;

CREATE OR REPLACE FUNCTION restore_sample(p_sample_id integer, p_admin_id integer)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE v_deleted boolean;
BEGIN
    SELECT is_deleted INTO v_deleted FROM samples WHERE sample_id = p_sample_id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Sample does not exist' USING ERRCODE = 'A0404'; END IF;
    IF NOT EXISTS (SELECT 1 FROM users WHERE user_id = p_admin_id AND role = 'admin' AND is_active) THEN
        RAISE EXCEPTION 'Active administrator required' USING ERRCODE = 'A0403';
    END IF;
    IF NOT v_deleted THEN RAISE EXCEPTION 'Sample is active' USING ERRCODE = 'A0409'; END IF;
    UPDATE samples SET is_deleted = false WHERE sample_id = p_sample_id;
END;
$$;

CREATE OR REPLACE FUNCTION soft_delete_sample(p_sample_id integer, p_user_id integer)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE v_owner integer; v_deleted boolean; v_role text;
BEGIN
    SELECT owner_id, is_deleted INTO v_owner, v_deleted FROM samples
    WHERE sample_id = p_sample_id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Sample does not exist' USING ERRCODE = 'A0404'; END IF;
    SELECT role INTO v_role FROM users WHERE user_id = p_user_id AND is_active;
    IF v_role IS NULL OR (v_owner <> p_user_id AND v_role <> 'admin') THEN
        RAISE EXCEPTION 'Active owner or administrator required' USING ERRCODE = 'A0403';
    END IF;
    IF v_deleted THEN RAISE EXCEPTION 'Sample already deleted' USING ERRCODE = 'A0409'; END IF;
    UPDATE samples SET is_deleted = true WHERE sample_id = p_sample_id;
END;
$$;

CREATE OR REPLACE FUNCTION trg_block_deleted_sample_rating()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_deleted boolean;
BEGIN
    IF NEW.sample_id IS NOT NULL THEN
        -- FOR SHARE conflicts with the non-key UPDATE used by soft deletion.
        -- Hold the lock until the rating/download/membership transaction ends.
        SELECT is_deleted INTO v_deleted FROM samples WHERE sample_id = NEW.sample_id FOR SHARE;
        IF NOT FOUND THEN RAISE EXCEPTION 'Sample does not exist' USING ERRCODE = 'A0404'; END IF;
        IF v_deleted THEN
            RAISE EXCEPTION 'Cannot rate sample %: sample is deleted', NEW.sample_id USING ERRCODE = 'A0409';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION trg_block_deleted_sample_download()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_deleted boolean;
BEGIN
    IF NEW.sample_id IS NOT NULL THEN
        -- FOR SHARE conflicts with the non-key UPDATE used by soft deletion.
        -- Hold the lock until the rating/download/membership transaction ends.
        SELECT is_deleted INTO v_deleted FROM samples WHERE sample_id = NEW.sample_id FOR SHARE;
        IF NOT FOUND THEN RAISE EXCEPTION 'Sample does not exist' USING ERRCODE = 'A0404'; END IF;
        IF v_deleted THEN
            RAISE EXCEPTION 'Cannot download sample %: sample is deleted', NEW.sample_id USING ERRCODE = 'A0409';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION trg_block_deleted_sample_collection()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_deleted boolean;
BEGIN
    IF NEW.sample_id IS NOT NULL THEN
        -- FOR SHARE conflicts with the non-key UPDATE used by soft deletion.
        -- Hold the lock until the rating/download/membership transaction ends.
        SELECT is_deleted INTO v_deleted FROM samples WHERE sample_id = NEW.sample_id FOR SHARE;
        IF NOT FOUND THEN RAISE EXCEPTION 'Sample does not exist' USING ERRCODE = 'A0404'; END IF;
        IF v_deleted THEN
            RAISE EXCEPTION 'Cannot add to a collection sample %: sample is deleted', NEW.sample_id USING ERRCODE = 'A0409';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS block_deleted_sample_collection ON collection_samples;
CREATE TRIGGER block_deleted_sample_collection BEFORE INSERT OR UPDATE ON collection_samples
FOR EACH ROW EXECUTE FUNCTION trg_block_deleted_sample_collection();

REVOKE EXECUTE ON FUNCTION restore_sample(integer, integer), soft_delete_sample(integer, integer),
    trg_block_deleted_sample_rating(), trg_block_deleted_sample_download(),
    trg_block_deleted_sample_collection() FROM PUBLIC;
COMMIT;
