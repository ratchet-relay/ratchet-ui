-- The setup token every instance prints, kept as is (not hashed: the owner's exception, so any
-- instance's log has it): set once by the first instance to start in setup mode, by an update that
-- succeeds only while it is null, and cleared when setup mode ends.
ALTER TABLE install ADD COLUMN setup_token VARCHAR(34);
