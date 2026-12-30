# File references

Core owns the reference history. A reference slot is identified by the tuple
`tenantId, businessType, businessId, purpose, referenceKey`. Each slot has at most one
active file. Use a constant key such as `DEFAULT` for a single-file field and a
stable item identifier for each file in a collection. The same file can appear
in any number of slots.

## Use the shared producer

1. Add the Orbit `framework-file-reference` dependency at the application's
   framework version. Enable it with `application.file-reference.enabled=true`.
2. Include `db/changelog/orbit/file-reference-outbox.xml` in the application's
   Liquibase changelog. IAM already has an equivalent outbox migration and uses
   its existing table. Use the same MySQL data source and transaction manager
   for business writes and registration, the same Redis database as Core for
   file locks, and the same Kafka cluster for event delivery.
3. Call `FileReferenceRegistration.set(tenantId, businessType, businessId, purpose,
   referenceKey, fileId)` in the transaction that changes the business record.
   Pass `null` to release the slot. Use a globally distinct `businessType` for
   each business entity type. Binding uses the current user's bearer token
   to validate file access in Core.
The shared producer reserves each new binding in Core before the business
transaction commits. Core clears the reservation in the same transaction that
consumes the Kafka event and records the active reference. A producer rollback
attempts to cancel its reservation. An unresolved reservation continues to
protect the file until its transaction outcome can be verified.

## Event contract

Publish JSON to `orbit.file-reference.changes`. Use the lowercase colon-delimited
slot tuple as the Kafka message key. Keep all events for a slot on that key and
publish them in business commit order.

```json
{
  "eventId": "715171cd-a00c-4cfd-a812-353122335f70",
  "tenantId": "tenant-1",
  "source": "inventory",
  "businessType": "DEVICE",
  "businessId": "device-42",
  "purpose": "PHOTO",
  "referenceKey": "front",
  "fileId": "00000000000000000000000000000001",
  "occurredAt": "2026-12-14T09:00:00Z"
}
```

Set `fileId` to the desired file to bind or replace the slot, or to JSON `null`
to release it. Use a fresh UUID for each committed change and the same UUID
for every retry of that change. Identifier fields accept ASCII letters, digits,
underscores, hyphens, and dots. The maximum length is 32 for `businessType` and 64
for the other slot fields. A file ID is 32 lowercase hexadecimal characters.

The shared producer writes the outbox event in the same local transaction as the
business change and acknowledges it locally after Kafka acknowledges delivery.

## File retention

Use the authenticated `GET /api/files/{id}/content` endpoint for previews and
downloads of files stored in the library. Core records the last successful
stream open. Metadata requests and hash matches do not count as reads.
Existing external URLs are outside this policy.

The retention job runs through the shared Quartz scheduler. Its
`JOB_PARAMETER` entry (`core-file-retention`) defaults to daily at 03:00
and controls activation and the cron schedule. The job considers files with no
active references or pending reservations and no read or metadata activity in
30 days. The file's creation time supplies the initial retention window.
Core keeps the metadata and reference history when deleting the stored bytes.

Deletion is disabled by default. The job reports up to 200 candidate file IDs
per run in preview mode. Before enabling deletion, deploy the reservation-aware
framework to all producers, drain events from older producers, and verify that
the records in Core cover existing business references.

```yaml
application:
  file-library:
    retention:
      days: 30
      delete-enabled: false
```

Tenant administrators can inspect references at `GET /api/files/{id}/references`.
Set `history=true` to include released slots. Kafka delivery is asynchronous,
so this query may briefly show the previous state of a slot.
