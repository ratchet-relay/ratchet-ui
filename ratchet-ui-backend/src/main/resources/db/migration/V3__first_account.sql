-- R5a: the first account, claimed once (across instances) by an update that succeeds only while
-- first_user_id is null. An install made before R5a takes its lowest user as the first account.
ALTER TABLE install ADD COLUMN first_user_id BIGINT REFERENCES app_user (id);

UPDATE install SET first_user_id = (SELECT MIN(id) FROM app_user) WHERE id = 1;

-- When the setup token first opened a session: from then on the token step shows done to every
-- browser. An install already past its first step counts as started when it was made.
ALTER TABLE install ADD COLUMN setup_started_at BIGINT;

UPDATE install SET setup_started_at = created_at
    WHERE id = 1 AND (step_done <> 'DATABASE' OR public_url IS NOT NULL OR state = 'DONE');

-- The wizard's last step is named CLUSTER since R5a.
UPDATE install SET step_done = 'CLUSTER' WHERE step_done = 'FIRST_CLUSTER';
