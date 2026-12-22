ALTER TABLE account ADD CONSTRAINT account_email_lowercase CHECK (email = lower(email));
