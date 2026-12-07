package com.ratchetrelay.ui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The check of answers against the committed OpenAPI document. */
class ApiShapesTest {

  private static final String JSON = "application/json";
  private static final String PROBLEM = "application/problem+json";

  @Test
  void aMatchingAnswerPasses() {
    String setup =
        """
        {"mode":"setup","steps":[{"id":"publicUrl","position":1,"state":"todo"}],"next":null}
        """;
    assertDoesNotThrow(() -> ApiShapes.check("GET", "/api/setup", 200, JSON, setup));
    String noNext =
        """
        {"mode":"done","steps":[]}
        """;
    assertDoesNotThrow(() -> ApiShapes.check("GET", "/api/setup", 200, JSON, noNext));
  }

  @Test
  void aMissingRequiredPropertyFails() {
    String body =
        """
        {"steps":[]}
        """;
    AssertionError e =
        assertThrows(
            AssertionError.class, () -> ApiShapes.check("GET", "/api/setup", 200, JSON, body));
    assertTrue(e.getMessage().contains("$.mode is missing"), e.getMessage());
  }

  @Test
  void aNullWhereTheSchemaTakesNoneFails() {
    String body =
        """
        {"mode":null,"steps":[{"id":"publicUrl","position":1,"state":null}]}
        """;
    AssertionError e =
        assertThrows(
            AssertionError.class, () -> ApiShapes.check("GET", "/api/setup", 200, JSON, body));
    assertTrue(e.getMessage().contains("$.mode is null"), e.getMessage());
    assertTrue(e.getMessage().contains("$.steps[0].state is null"), e.getMessage());
  }

  @Test
  void aPropertyTheDocumentDoesNotNameFails() {
    String body =
        """
        {"status":409,"title":"Conflict","reason":"state","surprise":1}
        """;
    AssertionError e =
        assertThrows(
            AssertionError.class,
            () -> ApiShapes.check("POST", "/api/setup/finish", 409, PROBLEM, body));
    assertTrue(e.getMessage().contains("$.surprise is not in the document"), e.getMessage());
  }

  @Test
  void aTemplatedPathAndANullableReferenceAreFollowed() {
    String cluster =
        """
        {"id":1,"name":"main","mode":"uploaded","state":"active","issuer":null,
         "certificate":{"spiffeId":"spiffe://example.org/a","notAfter":"2027-01-01T00:00:00Z",
                        "expired":"no"}}
        """;
    AssertionError e =
        assertThrows(
            AssertionError.class,
            () -> ApiShapes.check("GET", "/api/clusters", 200, JSON, "[" + cluster + "]"));
    assertTrue(e.getMessage().contains("$[0].certificate.expired is STRING"), e.getMessage());
  }

  @Test
  void otherAnswersAreNotChecked() {
    assertDoesNotThrow(() -> ApiShapes.check("GET", "/", 200, "text/html", "<html></html>"));
    assertDoesNotThrow(() -> ApiShapes.check("GET", "/v3/api-docs", 200, JSON, "{}"));
    assertDoesNotThrow(() -> ApiShapes.check("DELETE", "/api/clusters/1", 204, "", ""));
  }
}
