# CreatePolicyWorkflow executability inventory

Scope: CreatePolicyWorkflow through projection readiness. Activities themselves are intentionally not implemented here.

| Step | Required executable method | State after this iteration | Remaining work |
|---|---|---|---|
| GetDraft | Draft Service `GET /api/drafts/{draftId}` | READY in separate Draft Service | Implement Temporal Activity only |
| WaitPaymentStatusMessage (15d) | Temporal wait/signal | DSL READY | External payment->Temporal signal producer/bridge still required |
| ExtractPDNDataFromDraft | local preprocessing | MISSING | Implement Activity + Party candidate/binding extraction; Draft identity semantics must prevent role duplication |
| SendPDNDataToCustomerProfile | CPS `POST /api/parties` or NATS | SERVICE READY | Implement Activity; cross-Draft resolve/dedup semantics remain a CPS concern |
| ExtractInsuranceObjectDataFromDraft | local preprocessing | MISSING | Implement Activity + object candidate/binding extraction |
| SendInsuranceObjectDataToInsurObjectStorage | IOS `POST /api/objects` or NATS | SERVICE READY | Implement Activity; resolve strategy by object type remains future work |
| ResolvePolicyReferences | local transformation | MISSING | Implement Activity. Replace draft-local Party/Object references with resolved UUIDs and emit resolved Policy contract |
| CreatePolicy | Policy Write `POST /api/policies/resolved` | READY | Implement Activity only. Existing `POST /api/policies` remains unchanged |
| WaitPolicyProjectionReady | Temporal signal `policy_projection_ready` | BRIDGE READY | DSL wait block only; workflowId convention must be aligned with YAML worker |
| RunSubWorkflow PrintPolicyWorkflow | DSL subflow | OUT OF CURRENT SCOPE | Existing rendering/email/S3 pieces to be adapted later |

## Current critical gaps

1. ExtractPDNDataFromDraft Activity and preprocessing contract.
2. ExtractInsuranceObjectDataFromDraft Activity and preprocessing contract.
3. ResolvePolicyReferences Activity.
4. Payment status -> Temporal signal bridge/producer.
5. Agreement that CreatePolicyWorkflow workflowId is policyId (or configure `TEMPORAL_WORKFLOW_ID_PREFIX` accordingly).
6. Party/Object identity semantics in Draft. Draft Service intentionally stores opaque JSONB and does not solve domain identity itself.
