package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.PublicUrl;

/** Step 2 output: the URL and what follows from it. */
public record PublicUrlResponse(String url, String redirectUriTemplate, String relyingPartyId) {

    public static PublicUrlResponse of(PublicUrl url) {
        return new PublicUrlResponse(url.value(), url.redirectUriTemplate(), url.relyingPartyId());
    }
}
