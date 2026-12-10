package com.ratchetrelay.ui.dto.cluster;

import com.ratchetrelay.ui.dto.certificate.CertificateStateResponse;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A cluster in the list.
 *
 * @param id the id
 * @param name the name
 * @param mode {@code uploaded} or {@code issued}
 * @param state {@code active} or {@code pending}
 * @param trustDomain the trust domain of its server identity, such as {@code example.org}
 * @param addedBy the name shown of the user who added it, null once that user is gone
 * @param addedAt when it was added
 * @param issuer mode {@code issued}: whether its issuer is signed and in date; null otherwise
 * @param certificate the caller's certificate there, null for none
 */
public record ClusterListItemResponse(
    long id,
    String name,
    String mode,
    String state,
    String trustDomain,
    @Nullable String addedBy,
    Instant addedAt,
    ClusterResponse.@Nullable IssuerSummary issuer,
    @Nullable CertificateStateResponse certificate) {}
