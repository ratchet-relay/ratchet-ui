package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.TlsStep;
import com.ratchetrelay.ui.model.setup.TlsSwitch;
import com.ratchetrelay.ui.support.ApiNames;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;

/**
 * The TLS step: {@code choice} ({@code https}: this app serves HTTPS; {@code http}: HTTPS ends
 * before it, or nowhere; null until made), the two variables (never a value), the port (served now,
 * or the one a switch goes to; {@code portPreset}: set above the config file, not changed here),
 * whether this app serves HTTPS now, {@code switchState} ({@code none}, {@code switching}: the app
 * switches to HTTPS within seconds, then plain HTTP stops answering; {@code failed}: still on HTTP,
 * restart the app), {@code httpsUrl} (where to go once switched; null on plain HTTP with no
 * switch), and {@code checked}: the certificate served or to be served.
 *
 * <p>{@code httpsUrl} keeps the host and port the browser used when the port does not change:
 * behind a container's port mapping or a Kubernetes Service, that outside port leads to the same
 * inside port, which then speaks TLS. A new port is given as is, and is reachable only where it is
 * published (a container publishes only the ports it maps).
 */
public record TlsStepResponse(
    @Nullable String choice,
    VariableResponse certificate,
    VariableResponse key,
    int port,
    boolean portPreset,
    boolean serving,
    String switchState,
    @Nullable String httpsUrl,
    @Nullable TlsCertificateResponse checked) {

  /**
   * @param step the step
   * @param request the request: the host and port the browser used, and the port it reached
   * @return the response
   */
  public static TlsStepResponse of(TlsStep step, HttpServletRequest request) {
    boolean https = step.serving() || step.switchState() == TlsSwitch.SWITCHING;
    // The port the browser used (the Host header's), unless the step moves to another one.
    int port = step.port() == request.getLocalPort() ? request.getServerPort() : step.port();
    String host = request.getServerName();
    return new TlsStepResponse(
        step.choice().map(ApiNames::of).orElse(null),
        VariableResponse.of(step.certificate()),
        VariableResponse.of(step.key()),
        step.port(),
        step.portPreset(),
        step.serving(),
        ApiNames.of(step.switchState()),
        https ? "https://" + host + ":" + port + "/" : null,
        step.checked().map(TlsCertificateResponse::of).orElse(null));
  }
}
