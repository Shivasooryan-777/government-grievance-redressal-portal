-- Emails are now saved and looked up in lower case, so capitals no longer make a different account.
-- If two accounts differ only by capitals, both are left as they are for a person to decide.
update users set email = lower(email)
    where email <> lower(email)
      and not exists (
          select 1 from users other where other.id <> users.id and lower(other.email) = lower(users.email));
