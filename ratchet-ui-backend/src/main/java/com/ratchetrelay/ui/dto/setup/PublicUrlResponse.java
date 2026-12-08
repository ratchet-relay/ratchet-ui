package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.PublicUrlWarning;
import com.ratchetrelay.ui.support.ApiNames;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The public URL step: the URL and what follows from it, and {@code warnings}: {@code
 * notInCertificate} when this app serves HTTPS and the URL's host is not among its certificate's
 * names (taken anyway: a proxy in front may present another certificate).
 */
public record PublicUrlResponse(
    @Nullable String url,
    @Nullable String redirectUriTemplate,
    @Nullable String relyingPartyId,
    List<String> warnings) {

  /** No URL yet. */
  public static final PublicUrlResponse NONE = new PublicUrlResponse(null, null, null, List.of());

  public static PublicUrlResponse of(PublicUrl url, List<PublicUrlWarning> warnings) {
    return new PublicUrlResponse(
        url.value(),
        url.redirectUriTemplate(),
        url.relyingPartyId(),
        warnings.stream().map(ApiNames::of).toList());
  }
}
