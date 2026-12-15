# File references

Core owns the reference history. A reference slot is identified by the tuple
`tenantId, ownerType, ownerId, purpose, referenceKey`. Each slot has at most one
active file. Use a constant key such as `DEFAULT` for a single-file field and a
stable item identifier for each file in a collection. The same file can appear
in any number of slots.

## Publish committed changes

Publish JSON to `orbit.file-reference.changes`. Use the lowercase colon-delimited
slot tuple as the Kafka message key. Keep all events for a slot on that key and
publish them in business commit order.

```json
{
  "eventId": "715171cd-a00c-4cfd-a812-353122335f70",
  "tenantId": "tenant-1",
  "ownerType": "DEVICE",
  "ownerId": "device-42",
  "purpose": "PHOTO",
  "referenceKey": "front",
  "fileId": "00000000000000000000000000000001",
  "occurredAt": "2026-12-14T09:00:00Z"
}
```

Set `fileId` to the desired file to bind or replace the slot, or to JSON `null`
to release it. Use a fresh UUID for each committed change and the same UUID
for every retry of that change. Identifier fields accept ASCII letters, digits,
underscores, hyphens, and dots. The maximum length is 32 for `ownerType` and 64
for the other slot fields. A file ID is 32 lowercase hexadecimal characters.

Write an outbox event in the same local transaction as the business change and
acknowledge it locally after Kafka acknowledges delivery. IAM's
`FileReferenceRegistration` is the integration point for IAM callers.

## Protect archival

For a new binding, acquire the shared Redis lock `orbit:file-reference:<fileId>`,
validate that the canonical file is active via Core, and hold the lock until the
business transaction finishes. Register a `FileReferenceUsage` client in Core
to check the producer's committed source while an event may still be pending.
For producers in IAM, register a `FileReferenceUsageSource` to include their
committed usage in the existing IAM endpoint. Core blocks archival if any source
reports usage or cannot verify it.

Tenant administrators can query `GET /api/files/{id}/references`. Set
`history=true` to include released slots. Kafka delivery is asynchronous, so a
query can briefly show the previous state of a slot.
