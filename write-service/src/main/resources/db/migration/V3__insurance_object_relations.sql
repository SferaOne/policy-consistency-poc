alter table external_relation_request add column if not exists object_type varchar(100);
alter table external_relation_request add column if not exists resolved_target_id uuid;
-- party_type was mandatory in V2; external targets are now not limited to Customer Profile.
alter table external_relation_request alter column party_type drop not null;
