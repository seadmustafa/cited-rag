-- The invented organisations of the prototype. The e-mail addresses match the demo accounts in Keycloak.
-- Ids are hashes of short names, so tests can work them out. The documents are real files in demo/files,
-- and arrive through ingestion like any other. See DemoDocuments.java.

insert into organisation (id, alias, name, monthly_limit) values
  (md5('halden')::uuid, 'halden', 'Halden Ferries', 200),
  (md5('brygga')::uuid, 'brygga', 'Brygga Boatyard', 50)
on conflict do nothing;

insert into app_user (id, org_id, email, name, job, status) values
  (md5('ines')::uuid, md5('halden')::uuid, 'ines@halden.example', 'Ines Dahl', 'Deck officer', 'active'),
  (md5('tomas')::uuid, md5('halden')::uuid, 'tomas@halden.example', 'Tomas Berg', 'Fleet manager', 'active'),
  (md5('ruth')::uuid, md5('halden')::uuid, 'ruth@halden.example', 'Ruth Amsel', 'Legal counsel', 'active'),
  (md5('elin')::uuid, md5('halden')::uuid, 'elin@halden.example', 'Elin Vik', 'People and policy', 'active'),
  (md5('jonas')::uuid, md5('halden')::uuid, 'jonas@halden.example', 'Jonas Lund', 'Internal audit', 'active'),
  (md5('mira')::uuid, md5('halden')::uuid, 'mira@halden.example', 'Mira Holt', 'IT administrator', 'active'),
  (md5('per')::uuid, md5('halden')::uuid, 'per@halden.example', 'Per Nygaard', 'Former captain', 'suspended'),
  (md5('anja')::uuid, md5('brygga')::uuid, 'anja@brygga.example', 'Anja Moen', 'Yard manager', 'active'),
  (md5('leo')::uuid, md5('brygga')::uuid, 'leo@brygga.example', 'Leo Strand', 'Welder', 'active'),
  (md5('sami')::uuid, null, 'sami@cited-rag.example', 'Sami Rask', 'Runs the platform', 'active')
on conflict do nothing;

insert into user_role (user_id, org_id, role) values
  (md5('tomas')::uuid, md5('halden')::uuid, 'owner'),
  (md5('ruth')::uuid, md5('halden')::uuid, 'owner'),
  (md5('elin')::uuid, md5('halden')::uuid, 'owner'),
  (md5('jonas')::uuid, md5('halden')::uuid, 'auditor'),
  (md5('mira')::uuid, md5('halden')::uuid, 'admin'),
  (md5('anja')::uuid, md5('brygga')::uuid, 'owner'),
  (md5('anja')::uuid, md5('brygga')::uuid, 'admin'),
  (md5('sami')::uuid, null, 'operator')
on conflict do nothing;

insert into reader_group (id, org_id, name, everyone) values
  (md5('staff')::uuid, md5('halden')::uuid, 'All staff', true),
  (md5('crew')::uuid, md5('halden')::uuid, 'Crew', false),
  (md5('fleet')::uuid, md5('halden')::uuid, 'Fleet office', false),
  (md5('legal')::uuid, md5('halden')::uuid, 'Legal', false),
  (md5('hr')::uuid, md5('halden')::uuid, 'Human resources', false),
  (md5('b-staff')::uuid, md5('brygga')::uuid, 'All staff', true),
  (md5('b-sales')::uuid, md5('brygga')::uuid, 'Sales', false)
on conflict do nothing;

insert into group_member (org_id, group_id, user_id) values
  (md5('halden')::uuid, md5('staff')::uuid, md5('ines')::uuid),
  (md5('halden')::uuid, md5('crew')::uuid, md5('ines')::uuid),
  (md5('halden')::uuid, md5('staff')::uuid, md5('tomas')::uuid),
  (md5('halden')::uuid, md5('fleet')::uuid, md5('tomas')::uuid),
  (md5('halden')::uuid, md5('staff')::uuid, md5('ruth')::uuid),
  (md5('halden')::uuid, md5('legal')::uuid, md5('ruth')::uuid),
  (md5('halden')::uuid, md5('staff')::uuid, md5('elin')::uuid),
  (md5('halden')::uuid, md5('hr')::uuid, md5('elin')::uuid),
  (md5('halden')::uuid, md5('staff')::uuid, md5('jonas')::uuid),
  (md5('halden')::uuid, md5('staff')::uuid, md5('mira')::uuid),
  (md5('halden')::uuid, md5('staff')::uuid, md5('per')::uuid),
  (md5('halden')::uuid, md5('crew')::uuid, md5('per')::uuid),
  (md5('brygga')::uuid, md5('b-staff')::uuid, md5('anja')::uuid),
  (md5('brygga')::uuid, md5('b-sales')::uuid, md5('anja')::uuid),
  (md5('brygga')::uuid, md5('b-staff')::uuid, md5('leo')::uuid)
on conflict do nothing;

-- Phase 1 had documents without text. They make room for the real ones.
delete from document where id in (select document_id from document_version where storage_key like 'demo/%' and sha256 = '');
