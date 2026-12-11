-- Apply once to an existing MYNG database before enabling mobile registration.
-- If MySQL finds duplicate addresses, the ALTER fails without removing any accounts.
ALTER TABLE `user` ADD CONSTRAINT `uq_user_email` UNIQUE (`email`);
