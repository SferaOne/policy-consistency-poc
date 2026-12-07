# Full Draft decomposition

Temporary pre-Temporal implementation. `PolicyCommandService.create()` is still the orchestration/fat method.

Ownership rules for `__relations`:

- no `targetType` / `IMMUTABLE_VALUE`: data belongs to Policy and is stored locally;
- `targetType=CUSTOMER_PROFILE`: payload is sent to CPS; Policy stores only external UUIDv7 relation;
- `targetType=INSURANCE_OBJECT`: payload is sent to Insurance Object Service; Policy stores only external UUIDv7 relation.

Policy remains `TRANSIT` until every external relation request for its version is resolved. Only then `policy.projection.requested` is emitted.

External payloads are deliberately removed from `reason.payload`; otherwise decomposition would still leave PII/object master data in Policy DB.

## Temporal intent

The routing/orchestration currently implemented in the fat create method is transitional. Target flow moves these steps to `CreatePolicyWorkflow` activities after the payment gate:

1. Extract PDN from Draft.
2. Send PDN to Customer Profile and receive `partyId`.
3. Extract insurance-object data from Draft.
4. Send object data to Insurance Object Storage and receive `objectId`.
5. Call a narrow `CreatePolicyActivity` with already resolved external IDs plus policy-owned immutable data.

The target Policy command must not orchestrate CPS/Insurance Object itself.
