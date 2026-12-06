package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.ClusterCalls;
import com.ratchetrelay.ui.config.ClusterWrites;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.RefusedException.Reason;
import com.ratchetrelay.ui.model.audit.AuditDetails;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import com.ratchetrelay.ui.repository.UserCertRepository;
import com.ratchetrelay.ui.service.AuditService;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The {@link ClusterWrites} over {@link ClusterCalls} and the {@link AuditService}. */
public final class ClusterWritesImpl implements ClusterWrites {

    /** Refused before any call: nothing was tried on the cluster, so nothing is recorded. */
    private static final Set<Reason> BEFORE_ANY_CALL =
            Set.of(
                    Reason.NO_CERTIFICATE,
                    Reason.CERTIFICATE_EXPIRED,
                    Reason.NO_UNLOCK_METHOD,
                    Reason.CLUSTER_PENDING,
                    Reason.NO_ISSUER,
                    Reason.ISSUER_EXPIRED);

    /** Properties of a problem that go to the audit row's details (none holds a message value). */
    private static final List<String> PROBLEM_DETAILS =
            List.of("code", "extension", "extensionCode", "extensionText", "node", "leader");

    private final ClusterCalls calls;
    private final AuditService audit;
    private final UserCertRepository certificates;

    /**
     * @param calls calls to the clusters
     * @param audit the audit log
     * @param certificates the users' certificates, for the principal
     */
    public ClusterWritesImpl(
            ClusterCalls calls, AuditService audit, UserCertRepository certificates) {
        this.calls = calls;
        this.audit = audit;
        this.certificates = certificates;
    }

    @Override
    public <T> T write(
            long userId,
            String sessionId,
            long clusterId,
            String action,
            String target,
            Work<T> work) {
        AuditDetails details = new AuditDetails();
        T result;

        try {
            result = calls.call(userId, sessionId, clusterId, client -> work.run(client, details));
        } catch (RefusedException e) {
            if (!BEFORE_ANY_CALL.contains(e.reason())) {
                for (String name : PROBLEM_DETAILS) {
                    Object value = e.properties().get(name);

                    if (value != null) {
                        details.put(kebab(name), value);
                    }
                }

                record(
                        userId,
                        clusterId,
                        action,
                        target,
                        e.reason() == Reason.DENIED ? AuditOutcome.DENIED : AuditOutcome.FAILED,
                        e.reason().id(),
                        details);
            }

            throw e;
        } catch (LockedException e) {
            throw e;
        } catch (RuntimeException e) {
            record(
                    userId,
                    clusterId,
                    action,
                    target,
                    AuditOutcome.FAILED,
                    "unexpected: " + e.getClass().getSimpleName(),
                    details);
            throw e;
        }

        record(
                userId,
                clusterId,
                action,
                target,
                details.isPending() ? AuditOutcome.PENDING : AuditOutcome.OK,
                null,
                details);
        return result;
    }

    private void record(
            long userId,
            long clusterId,
            String action,
            String target,
            AuditOutcome outcome,
            String error,
            AuditDetails details) {
        AuditEvent.Builder event =
                AuditEvent.builder(action, outcome)
                        .userId(userId)
                        .clusterId(clusterId)
                        .principal(
                                certificates
                                        .find(userId, clusterId)
                                        .map(UserCertificate::info)
                                        .map(CertificateInfo::spiffeId)
                                        .orElse(null))
                        .target(target)
                        .error(error);

        for (Map.Entry<String, String> d : details.asMap().entrySet()) {
            event.detail(d.getKey(), d.getValue());
        }

        audit.record(event.build());
    }

    private static String kebab(String camel) {
        StringBuilder out = new StringBuilder();

        for (int i = 0; i < camel.length(); i++) {
            char c = camel.charAt(i);

            if (Character.isUpperCase(c)) {
                out.append('-').append(Character.toLowerCase(c));
            } else {
                out.append(c);
            }
        }

        return out.toString();
    }
}
