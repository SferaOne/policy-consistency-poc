alter table relation add column if not exists target_system varchar(100);
create table if not exists external_relation_request(
    request_id uuid primary key,
    policy_id uuid not null references policy(policy_id),
    policy_version bigint not null,
    relation_type varchar(100) not null,
    target_system varchar(100) not null,
    party_type varchar(32) not null,
    status varchar(16) not null check(status in('PENDING','RESOLVED','FAILED')),
    party_id uuid,
    created_reason_id uuid not null references reason(reason_id),
    created_at timestamptz not null default now(),
    resolved_at timestamptz
);
create index if not exists external_relation_pending_idx on external_relation_request(policy_id,policy_version,status);
