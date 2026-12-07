package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.PublicUrl;
import org.jspecify.annotations.Nullable;

/** Step 2 output: the URL and what follows from it. */
public record PublicUrlResponse(
    @Nullable String url, @Nullable String redirectUriTemplate, @Nullable String relyingPartyId) {

  public static PublicUrlResponse of(PublicUrl url) {
    return new PublicUrlResponse(url.value(), url.redirectUriTemplate(), url.relyingPartyId());
  }
}
