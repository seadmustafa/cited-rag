-- The demo documents, with pages and without files. For tests about permissions, which need no parser.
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

insert into document_version (id, org_id, document_id, number, sha256, storage_key, file_name, media_type, embedding_model) values
  (md5('handbook-1')::uuid, md5('halden')::uuid, md5('handbook')::uuid, 1, '', 'demo/handbook-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('policy-1')::uuid, md5('halden')::uuid, md5('policy')::uuid, 1, '', 'demo/policy-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('incident-1')::uuid, md5('halden')::uuid, md5('incident')::uuid, 1, '', 'demo/incident-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('manual-1')::uuid, md5('halden')::uuid, md5('manual')::uuid, 1, '', 'demo/manual-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('manual-2')::uuid, md5('halden')::uuid, md5('manual')::uuid, 2, '', 'demo/manual-2', 'x.pdf', 'application/pdf', 'none'),
  (md5('email-1')::uuid, md5('halden')::uuid, md5('email')::uuid, 1, '', 'demo/email-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('charter-1')::uuid, md5('halden')::uuid, md5('charter')::uuid, 1, '', 'demo/charter-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('minutes-1')::uuid, md5('halden')::uuid, md5('minutes')::uuid, 1, '', 'demo/minutes-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('pay-1')::uuid, md5('halden')::uuid, md5('pay')::uuid, 1, '', 'demo/pay-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('yard-1')::uuid, md5('brygga')::uuid, md5('yard')::uuid, 1, '', 'demo/yard-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('prices-1')::uuid, md5('brygga')::uuid, md5('prices')::uuid, 1, '', 'demo/prices-1', 'x.pdf', 'application/pdf', 'none'),
  (md5('offers-1')::uuid, md5('brygga')::uuid, md5('offers')::uuid, 1, '', 'demo/offers-1', 'x.pdf', 'application/pdf', 'none')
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
