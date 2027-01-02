-- Lets the database go straight to a citizen's complaints, a department's queue and a complaint's history
-- instead of reading every row. Ratings are already covered by feedbacks_grievance_round_key.
create index idx_grievances_citizen on grievances (citizen_id, created_at);
create index idx_grievances_department_status on grievances (department_id, status);
create index idx_resolution_logs_grievance on resolution_logs (grievance_id);
