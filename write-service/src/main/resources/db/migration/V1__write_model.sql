create table reason(reason_id uuid primary key, reason_type varchar(32) not null, payload jsonb not null, created_at timestamptz not null default now());
create table policy(policy_id uuid primary key, current_version bigint not null, state varchar(16) not null check(state in('READY','TRANSIT')), created_at timestamptz not null, updated_at timestamptz not null);
create table immutable_value(value_id uuid primary key, value_type varchar(100) not null, payload jsonb not null, created_at timestamptz not null);
create table relation(relation_id uuid primary key, policy_id uuid not null references policy(policy_id), relation_type varchar(100) not null, target_type varchar(50) not null, target_id uuid not null, valid_from timestamptz not null, valid_to timestamptz, created_reason_id uuid not null references reason(reason_id), closed_reason_id uuid references reason(reason_id));
create index relation_active_idx on relation(policy_id,relation_type) where valid_to is null;
create table outbox(event_id uuid primary key, subject varchar(200) not null, payload jsonb not null, status varchar(16) not null, created_at timestamptz not null, published_at timestamptz);
