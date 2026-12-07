package com.ratchetrelay.ui.dto.message;

import org.jspecify.annotations.Nullable;

/**
 * One message to publish.
 *
 * @param id its id, a UUID; null or empty for a new one
 * @param value the value, as the encoding says
 * @param encoding utf8 (the default) or base64
 */
public record PublishRequest(@Nullable String id, String value, @Nullable String encoding) {

  /** Never shows the value. */
  @Override
  public String toString() {
    return "PublishRequest{" + id + ", " + encoding + "}";
  }
}
