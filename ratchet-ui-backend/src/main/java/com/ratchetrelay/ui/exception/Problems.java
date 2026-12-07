package com.ratchetrelay.ui.exception;

import com.ratchetrelay.ui.support.ApiNames;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/**
 * RFC 9457 problem details written by filters, outside Spring MVC (controllers use {@code
 * ProblemDetail}).
 */
public final class Problems {

  private Problems() {}

  /**
   * Writes a problem detail as the response.
   *
   * @param response the response
   * @param status the status
   * @param detail the detail text; plain words, never a secret
   * @throws IOException when the response cannot be written
   */
  public static void write(HttpServletResponse response, HttpStatus status, String detail)
      throws IOException {
    write(response, status, detail, null);
  }

  /**
   * Writes a problem detail with a {@code reason} as the response.
   *
   * @param response the response
   * @param status the status
   * @param detail the detail text; plain words, never a secret
   * @param reason the reason, lower camel case, or null for none
   * @throws IOException when the response cannot be written
   */
  public static void write(
      HttpServletResponse response, HttpStatus status, String detail, String reason)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response
        .getWriter()
        .write(
            "{\"type\":\"about:blank\",\"title\":\""
                + json(status.getReasonPhrase())
                + "\",\"status\":"
                + status.value()
                + ",\"detail\":\""
                + json(detail)
                + "\""
                + (reason == null ? "" : ",\"reason\":\"" + json(reason) + "\"")
                + "}");
  }

  /**
   * The {@code reason} of a problem from an enum constant: lower camel case ({@code STALE_VERSION}
   * is {@code staleVersion}), as every reason in the API, so a browser uses it as is.
   *
   * @param value the constant
   * @return the reason
   */
  public static String reason(Enum<?> value) {
    return ApiNames.of(value);
  }

  private static String json(String text) {
    StringBuilder out = new StringBuilder(text.length());

    for (char c : text.toCharArray()) {
      if (c == '"' || c == '\\') {
        out.append('\\').append(c);
      } else if (c < 0x20) {
        out.append(String.format("\\u%04x", (int) c));
      } else {
        out.append(c);
      }
    }

    return out.toString();
  }
}
