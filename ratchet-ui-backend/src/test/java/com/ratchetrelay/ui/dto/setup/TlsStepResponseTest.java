package com.ratchetrelay.ui.dto.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.ratchetrelay.ui.model.setup.TlsStep;
import com.ratchetrelay.ui.model.setup.TlsSwitch;
import com.ratchetrelay.ui.model.setup.VariableSource;
import com.ratchetrelay.ui.model.setup.VariableState;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** Where the TLS step sends the browser once the app switches to HTTPS. */
class TlsStepResponseTest {

  private static final VariableState NONE = new VariableState(null, false, VariableSource.NONE);

  /** Behind a port mapping (8443 outside, 8080 inside): the port the browser used. */
  @Test
  void theSamePortKeepsThePortTheBrowserUsed() {
    TlsStepResponse r = TlsStepResponse.of(switching(8080), request("ui.example.com", 8443, 8080));
    assertEquals("https://ui.example.com:8443/", r.httpsUrl());
  }

  /** A Kubernetes Service on 80: the same port speaks TLS after the switch. */
  @Test
  void theDefaultPortIsKeptToo() {
    TlsStepResponse r = TlsStepResponse.of(switching(8080), request("ui.example.com", 80, 8080));
    assertEquals("https://ui.example.com:80/", r.httpsUrl());
  }

  /** Another port: given as is (reachable only where published). */
  @Test
  void anotherPortIsGivenAsIs() {
    TlsStepResponse r = TlsStepResponse.of(switching(9443), request("localhost", 8080, 8080));
    assertEquals("https://localhost:9443/", r.httpsUrl());
  }

  @Test
  void noUrlOnPlainHttpWithNoSwitch() {
    TlsStep step = TlsStep.builder().variables(NONE, NONE).port(8080, false).build();
    assertNull(TlsStepResponse.of(step, request("localhost", 8080, 8080)).httpsUrl());
  }

  private static TlsStep switching(int port) {
    return TlsStep.builder()
        .variables(NONE, NONE)
        .port(port, false)
        .switchState(TlsSwitch.SWITCHING)
        .build();
  }

  private static MockHttpServletRequest request(String host, int serverPort, int localPort) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setServerName(host);
    request.setServerPort(serverPort);
    request.setLocalPort(localPort);
    return request;
  }
}
