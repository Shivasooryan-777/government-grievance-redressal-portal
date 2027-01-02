-- Supports the complaint rules: due dates, limited reopening, dated history and safe parallel updates.
-- New columns have defaults, so the previous app version keeps working while a deploy is in progress.

-- Times were stored without a time zone by a server running in UTC.
alter table departments alter column created_at set data type timestamp(6) with time zone using created_at at time zone 'UTC';
alter table users alter column created_at set data type timestamp(6) with time zone using created_at at time zone 'UTC';
alter table grievances alter column created_at set data type timestamp(6) with time zone using created_at at time zone 'UTC';
alter table grievances alter column updated_at set data type timestamp(6) with time zone using updated_at at time zone 'UTC';
alter table feedbacks alter column submitted_at set data type timestamp(6) with time zone using submitted_at at time zone 'UTC';
alter table resolution_logs alter column logged_at set data type timestamp(6) with time zone using logged_at at time zone 'UTC';

alter table grievances add column resolved_at timestamp(6) with time zone;
alter table grievances add column due_at timestamp(6) with time zone default (current_timestamp + interval '15' day) not null;
alter table grievances add column reopen_count integer default 0 not null;
alter table grievances add column version bigint default 0 not null;

-- History now records what changed. Entries without an officer were made by the citizen.
alter table resolution_logs alter column gro_id drop not null;
alter table resolution_logs add column event varchar(30) default 'STATUS_CHANGED' not null;
alter table resolution_logs add column from_status varchar(20);
alter table resolution_logs add column to_status varchar(20);

-- One rating per resolution instead of one per complaint.
alter table feedbacks add column round_number integer default 0 not null;
alter table feedbacks drop constraint if exists feedbacks_grievance_id_key;
alter table feedbacks add constraint feedbacks_grievance_round_key unique (grievance_id, round_number);

-- Fill the new columns for complaints that already exist.
update grievances set due_at = created_at + interval '15' day;
update grievances set reopen_count = 1
    where id in (select grievance_id from feedbacks where is_appealed = true);
update grievances set resolved_at = coalesce(
        (select max(l.logged_at) from resolution_logs l where l.grievance_id = grievances.id), updated_at, created_at)
    where status = 'RESOLVED';
update resolution_logs set to_status = action_taken
    where action_taken in ('PENDING', 'IN_PROGRESS', 'RESOLVED', 'REJECTED');
