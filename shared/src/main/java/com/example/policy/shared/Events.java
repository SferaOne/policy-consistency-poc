package com.example.policy.shared;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
public final class Events {
 private Events() {}
 public record ProjectionRequested(UUID eventId, UUID policyId, long version, Instant occurredAt) {}
 public record ProjectionReady(UUID eventId, UUID policyId, long version, Instant occurredAt) {}
 public record PartyCreateRequested(UUID requestId, UUID policyId, String relationType, String partyType, Map<String,Object> attributes, Instant occurredAt) {}
 public record PartyResolved(UUID requestId, UUID policyId, String relationType, UUID partyId, String status, Instant occurredAt) {}
 public record InsuranceObjectCreateRequested(UUID requestId, UUID policyId, String relationType, String objectType, Map<String,Object> data, Instant occurredAt) {}
 public record InsuranceObjectResolved(UUID requestId, UUID policyId, String relationType, UUID objectId, String status, Instant occurredAt) {}
}
