package com.example.policy.shared;
public final class NatsSubjects {
    private NatsSubjects() {}
    public static final String PROJECTION_REQUESTED = "policy.projection.requested";
    public static final String PROJECTION_READY = "policy.projection.ready";
    public static final String CPS_PARTY_CREATE_REQUESTED = "cps.party.create.requested";
    public static final String CPS_PARTY_RESOLVED = "cps.party.resolved";
    public static final String INSURANCE_OBJECT_CREATE_REQUESTED = "insurance-object.create.requested";
    public static final String INSURANCE_OBJECT_RESOLVED = "insurance-object.resolved";
}
