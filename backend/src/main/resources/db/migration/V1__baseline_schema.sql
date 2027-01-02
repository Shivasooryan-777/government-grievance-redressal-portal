-- Tables exactly as Hibernate created them up to release v1.0.0.
-- Existing databases skip this script (see spring.flyway.baseline-on-migrate).
-- Never edit a script once it has been deployed: add a new V2__, V3__ ... instead.

create table departments (
    id bigserial not null,
    code varchar(255) not null unique,
    created_at timestamp(6),
    description varchar(255),
    name varchar(255) not null unique,
    primary key (id)
);

create table users (
    id bigserial not null,
    created_at timestamp(6),
    email varchar(255) not null unique,
    name varchar(255) not null,
    password varchar(255) not null,
    phone_number varchar(255),
    role varchar(255) not null check (role in ('CITIZEN', 'GRO')),
    department_id bigint,
    primary key (id),
    constraint fksbg59w8q63i0oo53rlgvlcnjq foreign key (department_id) references departments
);

create table grievances (
    id bigserial not null,
    created_at timestamp(6) not null,
    description text not null,
    priority varchar(255) not null check (priority in ('LOW', 'MEDIUM', 'HIGH')),
    status varchar(255) not null check (status in ('PENDING', 'IN_PROGRESS', 'RESOLVED', 'REJECTED')),
    subject varchar(255) not null,
    tracking_id varchar(255) not null unique,
    updated_at timestamp(6),
    citizen_id bigint not null,
    department_id bigint,
    primary key (id),
    constraint fk132386kb3pn3xx80yageut8qj foreign key (citizen_id) references users,
    constraint fklgnwqqtyrk9eu1tlh5e0s3x9h foreign key (department_id) references departments
);

create table feedbacks (
    id bigserial not null,
    appeal_reason text,
    comment text,
    is_appealed boolean not null,
    rating integer not null,
    submitted_at timestamp(6) not null,
    grievance_id bigint not null unique,
    primary key (id),
    constraint fkdmvsasx2arjfgjraa83jdpqot foreign key (grievance_id) references grievances
);

create table resolution_logs (
    id bigserial not null,
    action_taken varchar(255) not null,
    logged_at timestamp(6) not null,
    remarks text not null,
    grievance_id bigint not null,
    gro_id bigint not null,
    primary key (id),
    constraint fkaj3h2j6pajqdysupcnk7mhucb foreign key (grievance_id) references grievances,
    constraint fkfnxekiwi12uuxol6mypkolruh foreign key (gro_id) references users
);
