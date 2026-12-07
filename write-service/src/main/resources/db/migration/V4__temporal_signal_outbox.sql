create table if not exists temporal_signal_outbox(
    signal_id uuid primary key,
    workflow_id varchar(255) not null,
    signal_name varchar(120) not null,
    payload jsonb not null,
    dedupe_key varchar(255) not null unique,
    status varchar(16) not null check(status in ('NEW','SENT')),
    created_at timestamptz not null default now(),
    sent_at timestamptz
);
create index if not exists temporal_signal_outbox_new_idx on temporal_signal_outbox(created_at) where status='NEW';
