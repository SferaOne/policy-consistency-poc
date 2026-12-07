package com.example.policy.shared;

import io.nats.client.Connection;
import io.nats.client.api.RetentionPolicy;
import io.nats.client.api.StorageType;
import io.nats.client.api.StreamConfiguration;

import java.time.Duration;

public final class NatsTopology {
    private NatsTopology() {}

    public static final String STREAM_NAME = "POLICY_CONSISTENCY";
    public static final String CPS_STREAM_NAME = "CUSTOMER_PROFILE_INTEGRATION";
    public static final String INSURANCE_OBJECT_STREAM_NAME = "INSURANCE_OBJECT_INTEGRATION";

    public static void ensureStream(Connection c) throws Exception {
        var m = c.jetStreamManagement();
        try {
            m.getStreamInfo(STREAM_NAME);
        } catch (Exception e) {
            try {
                m.addStream(StreamConfiguration.builder()
                        .name(STREAM_NAME)
                        .subjects(NatsSubjects.PROJECTION_REQUESTED, NatsSubjects.PROJECTION_READY)
                        .storageType(StorageType.File)
                        .retentionPolicy(RetentionPolicy.Limits)
                        .maxAge(Duration.ofDays(7))
                        .build());
            } catch (Exception ignored) {
            }
        }
    }
    public static void ensureCpsStream(Connection c) throws Exception {
        var m = c.jetStreamManagement();
        try {
            m.getStreamInfo(CPS_STREAM_NAME);
        } catch (Exception e) {
            try {
                m.addStream(StreamConfiguration.builder()
                        .name(CPS_STREAM_NAME)
                        .subjects(NatsSubjects.CPS_PARTY_CREATE_REQUESTED, NatsSubjects.CPS_PARTY_RESOLVED)
                        .storageType(StorageType.File)
                        .retentionPolicy(RetentionPolicy.Limits)
                        .maxAge(Duration.ofDays(7))
                        .build());
            } catch (Exception ignored) {}
        }
    }

    public static void ensureInsuranceObjectStream(Connection c) throws Exception {
        var m = c.jetStreamManagement();
        try { m.getStreamInfo(INSURANCE_OBJECT_STREAM_NAME); } catch (Exception e) {
            try { m.addStream(StreamConfiguration.builder().name(INSURANCE_OBJECT_STREAM_NAME)
                    .subjects(NatsSubjects.INSURANCE_OBJECT_CREATE_REQUESTED, NatsSubjects.INSURANCE_OBJECT_RESOLVED)
                    .storageType(StorageType.File).retentionPolicy(RetentionPolicy.Limits).maxAge(Duration.ofDays(7)).build()); }
            catch (Exception ignored) {}
        }
    }

}
