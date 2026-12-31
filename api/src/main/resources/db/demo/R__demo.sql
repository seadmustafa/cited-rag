-- The invented organisations of the prototype. The e-mail addresses match the demo accounts in Keycloak.
-- Ids are hashes of short names, so tests can work them out. Documents have pages but no text yet:
-- the real files, and their passages, come with ingestion in phase 2.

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

insert into document (id, org_id, owner_id, title) values
  (md5('handbook')::uuid, md5('halden')::uuid, md5('elin')::uuid, 'Crew Handbook'),
  (md5('policy')::uuid, md5('halden')::uuid, md5('elin')::uuid, 'Passenger Rights Policy'),
  (md5('incident')::uuid, md5('halden')::uuid, md5('tomas')::uuid, 'Incident Report 25-014'),
  (md5('manual')::uuid, md5('halden')::uuid, md5('tomas')::uuid, 'MV Skarven Technical Manual'),
  (md5('email')::uuid, md5('halden')::uuid, md5('tomas')::uuid, 'E-mail from Brannvik Fire Systems'),
  (md5('charter')::uuid, md5('halden')::uuid, md5('tomas')::uuid, 'Charter Agreement, MV Skarven'),
  (md5('minutes')::uuid, md5('halden')::uuid, md5('ruth')::uuid, 'Board Minutes, October 2025'),
  (md5('pay')::uuid, md5('halden')::uuid, md5('elin')::uuid, 'Pay Bands 2026'),
  (md5('yard')::uuid, md5('brygga')::uuid, md5('anja')::uuid, 'Yard Safety Rules'),
  (md5('prices')::uuid, md5('brygga')::uuid, md5('anja')::uuid, 'Dock Prices 2026'),
  (md5('offers')::uuid, md5('brygga')::uuid, md5('anja')::uuid, 'Customer Offers, Confidential')
on conflict do nothing;

insert into document_version (id, org_id, document_id, number, sha256, storage_key, status) values
  (md5('handbook-1')::uuid, md5('halden')::uuid, md5('handbook')::uuid, 1, '', 'demo/handbook-1', 'ready'),
  (md5('policy-1')::uuid, md5('halden')::uuid, md5('policy')::uuid, 1, '', 'demo/policy-1', 'ready'),
  (md5('incident-1')::uuid, md5('halden')::uuid, md5('incident')::uuid, 1, '', 'demo/incident-1', 'ready'),
  (md5('manual-1')::uuid, md5('halden')::uuid, md5('manual')::uuid, 1, '', 'demo/manual-1', 'ready'),
  (md5('manual-2')::uuid, md5('halden')::uuid, md5('manual')::uuid, 2, '', 'demo/manual-2', 'ready'),
  (md5('email-1')::uuid, md5('halden')::uuid, md5('email')::uuid, 1, '', 'demo/email-1', 'ready'),
  (md5('charter-1')::uuid, md5('halden')::uuid, md5('charter')::uuid, 1, '', 'demo/charter-1', 'ready'),
  (md5('minutes-1')::uuid, md5('halden')::uuid, md5('minutes')::uuid, 1, '', 'demo/minutes-1', 'ready'),
  (md5('pay-1')::uuid, md5('halden')::uuid, md5('pay')::uuid, 1, '', 'demo/pay-1', 'ready'),
  (md5('yard-1')::uuid, md5('brygga')::uuid, md5('yard')::uuid, 1, '', 'demo/yard-1', 'ready'),
  (md5('prices-1')::uuid, md5('brygga')::uuid, md5('prices')::uuid, 1, '', 'demo/prices-1', 'ready'),
  (md5('offers-1')::uuid, md5('brygga')::uuid, md5('offers')::uuid, 1, '', 'demo/offers-1', 'ready')
on conflict do nothing;

update document d set current_version_id = v.id
from document_version v
where d.current_version_id is null and v.document_id = d.id and v.storage_key like 'demo/%'
  and v.number = (select max(number) from document_version where document_id = d.id);

insert into page (org_id, document_id, version_id, number, width, height)
select d.org_id, d.id, v.id, n, 595, 842
from (values
  (md5('handbook')::uuid, 4),
  (md5('policy')::uuid, 3),
  (md5('incident')::uuid, 2),
  (md5('manual')::uuid, 4),
  (md5('email')::uuid, 1),
  (md5('charter')::uuid, 4),
  (md5('minutes')::uuid, 2),
  (md5('pay')::uuid, 1),
  (md5('yard')::uuid, 2),
  (md5('prices')::uuid, 1),
  (md5('offers')::uuid, 1)
) as size (document_id, pages)
join document d on d.id = size.document_id
join document_version v on v.document_id = d.id and v.storage_key like 'demo/%'
cross join generate_series(1, size.pages) n
on conflict do nothing;

insert into document_grant (org_id, document_id, group_id) values
  (md5('halden')::uuid, md5('handbook')::uuid, md5('staff')::uuid),
  (md5('halden')::uuid, md5('policy')::uuid, md5('staff')::uuid),
  (md5('halden')::uuid, md5('incident')::uuid, md5('staff')::uuid),
  (md5('halden')::uuid, md5('manual')::uuid, md5('crew')::uuid),
  (md5('halden')::uuid, md5('manual')::uuid, md5('fleet')::uuid),
  (md5('halden')::uuid, md5('email')::uuid, md5('crew')::uuid),
  (md5('halden')::uuid, md5('email')::uuid, md5('fleet')::uuid),
  (md5('halden')::uuid, md5('charter')::uuid, md5('fleet')::uuid),
  (md5('halden')::uuid, md5('charter')::uuid, md5('legal')::uuid),
  (md5('halden')::uuid, md5('minutes')::uuid, md5('legal')::uuid),
  (md5('halden')::uuid, md5('pay')::uuid, md5('fleet')::uuid),
  (md5('halden')::uuid, md5('pay')::uuid, md5('hr')::uuid),
  (md5('brygga')::uuid, md5('yard')::uuid, md5('b-staff')::uuid),
  (md5('brygga')::uuid, md5('prices')::uuid, md5('b-staff')::uuid),
  (md5('brygga')::uuid, md5('offers')::uuid, md5('b-sales')::uuid)
on conflict do nothing;
