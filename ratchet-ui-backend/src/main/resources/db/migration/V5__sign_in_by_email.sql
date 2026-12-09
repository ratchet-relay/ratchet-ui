-- Local accounts sign in with their e-mail address; the user name is gone. email: the sign-in
-- address (lower case), held from registration on, before the account's address is confirmed
-- (app_user.email is set only by the confirmation link). Filled from the confirmed address, else the
-- latest pending one; an account with neither (made while mail was off, before local accounts needed
-- mail) signs in with its old user name, made an address under the reserved .invalid domain when it
-- was not one.
ALTER TABLE local_credential ADD COLUMN email VARCHAR(320);

UPDATE local_credential c SET email = COALESCE(
    (SELECT u.email FROM app_user u WHERE u.id = c.user_id),
    (SELECT t.email FROM email_token t WHERE t.user_id = c.user_id AND t.purpose = 'confirm'
        ORDER BY t.created_at DESC LIMIT 1),
    CASE WHEN c.user_name LIKE '%@%' THEN c.user_name ELSE c.user_name || '@local.invalid' END);

ALTER TABLE local_credential ALTER COLUMN email SET NOT NULL;
ALTER TABLE local_credential ADD CONSTRAINT local_credential_email UNIQUE (email);
ALTER TABLE local_credential DROP COLUMN user_name;

-- The local method's default name follows: an install that kept it shows the new one.
UPDATE auth_provider SET display_name = 'Email and password'
    WHERE slug = 'local' AND display_name = 'User name and password';
