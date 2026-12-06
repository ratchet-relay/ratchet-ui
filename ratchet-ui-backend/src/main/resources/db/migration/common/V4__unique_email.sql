-- U2c: at most one user holds a given e-mail address, verified or not (owner, 2026-12-05). Sign-ins keep
-- it so: a verified address takes the address from an unverified holder; an unverified address someone
-- else holds is not stored.

-- Addresses held twice before this rule: a verified holder keeps its address, else the oldest user does;
-- the other (unverified) holders lose theirs.
UPDATE app_user SET email = NULL, email_verified = FALSE
WHERE email IS NOT NULL AND NOT email_verified
  AND EXISTS (SELECT 1 FROM app_user o
              WHERE o.email = app_user.email AND o.id <> app_user.id AND (o.email_verified OR o.id < app_user.id));

DROP INDEX app_user_verified_email;
CREATE UNIQUE INDEX app_user_email ON app_user (email);
