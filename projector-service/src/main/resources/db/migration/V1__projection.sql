create table policy_projection(policy_id uuid primary key, version bigint not null, document jsonb not null, updated_at timestamptz not null);
