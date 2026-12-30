# Business object references

Use `source` for the producing application, `businessType` for a globally stable object code and `businessId` for the object's identifier. Always scope lookups to the authenticated tenant. Multiple applications can report on the same object. Source identifies the producer and may differ between records.

For example, IAM emits a welcome message with `source=iam`, `businessType=TENANT`, the tenant ID as `businessId` and `messageType=TENANT_WELCOME`. The last field selects the template. Standalone notifications have no object reference.

## Adding an object type

1. Implement the framework-core `BusinessDescriptor` contract in the owning service's enum. Use the same compile-time constant for audit annotations and the enum value. Keep codes globally unique and use uppercase ASCII with underscores. Use at most 32 characters when the object can own files.
2. Add a Core Liquibase changeset for the system dictionary category `BUSINESS_TYPE`. Use the exact code as the item code, a localized label as the name and a null tenant ID. Dictionary item codes are unique across categories. Preserve codes when renaming labels.
3. Publish the code as a string. Consumers accept unknown codes. The task and inbox pages display the raw code if no active dictionary label is available.

## Rollout

Build the framework snapshot used by the services. Upgrade Core and Message consumers and run their Liquibase changes before deploying IAM, Authorization and other producers. Deploy the web client after the APIs. For rollback, stop new producers and drain pending events before restoring consumers.

The new readers accept the old audit, file and notification field names. Existing database columns retain their names. The message table keeps the template scenario in `business`. Existing welcome messages can be linked by tenant ID. Other standalone notifications remain unlinked. File reference slots retain their existing key and historical references may have no source. Audit filters accept both old and current codes without modifying stored audit records.
