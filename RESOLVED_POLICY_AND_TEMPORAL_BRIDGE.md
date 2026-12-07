# Resolved Policy endpoint and Temporal projection-ready bridge

## New endpoint

`POST /api/policies/resolved`

This endpoint is additive. Existing `POST /api/policies` is unchanged.

Example:

```json
{
  "policyId": "0199f8f8-4c5b-7a21-8b10-9b4c410ff001",
  "__relations": [
    {
      "type": "POLICY_HOLDER",
      "targetType": "EXTERNAL",
      "targetSystem": "CUSTOMER_PROFILE",
      "targetId": "0199f8f8-4c5b-7a21-8b10-9b4c410ff101"
    },
    {
      "type": "OWNER",
      "targetType": "EXTERNAL",
      "targetSystem": "CUSTOMER_PROFILE",
      "targetId": "0199f8f8-4c5b-7a21-8b10-9b4c410ff101"
    },
    {
      "type": "INSURED_OBJECT",
      "targetType": "EXTERNAL",
      "targetSystem": "INSURANCE_OBJECT",
      "targetId": "0199f8f8-4c5b-7a21-8b10-9b4c410ff201"
    },
    {
      "type": "POLICY_TERMS",
      "targetType": "IMMUTABLE_VALUE",
      "value": {"premiumAmount": 10039.2}
    }
  ]
}
```

External relations are forbidden from carrying a `value` payload. The endpoint does not call CPS or Insurance Object Service.

`policyId` is optional for compatibility, but Temporal orchestration should provide it before persistence so `workflowId == policyId` can be used.

## Projection-ready -> Temporal signal

`policy.projection.ready` is consumed from JetStream. Policy state transition to `READY` and creation of a `temporal_signal_outbox` record happen in one local transaction. A scheduled publisher signals the Temporal workflow using untyped WorkflowStub:

- workflow id: `${TEMPORAL_WORKFLOW_ID_PREFIX}${policyId}`
- signal: `policy_projection_ready`
- payload: `{policy_id, version}`

Failed Temporal delivery leaves the signal outbox row in `NEW` for retry.
