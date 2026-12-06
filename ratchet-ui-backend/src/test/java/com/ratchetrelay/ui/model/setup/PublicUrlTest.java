package com.ratchetrelay.ui.model.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ratchetrelay.ui.exception.SetupException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

public class PublicUrlTest {

    @ParameterizedTest
    @CsvSource({
        "https://ui.example.com, https://ui.example.com",
        "https://UI.Example.com/, https://ui.example.com",
        "https://ui.example.com:443, https://ui.example.com",
        "https://ui.example.com:8443, https://ui.example.com:8443",
        "http://localhost:8080, http://localhost:8080",
        "http://127.0.0.1, http://127.0.0.1",
        "' https://ui.example.com ', https://ui.example.com"
    })
    void normalForm(String input, String expected) {
        assertEquals(expected, PublicUrl.parse(input).value());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "", "ui.example.com", "http://ui.example.com", "ftp://ui.example.com",
                        "https://ui.example.com/ratchet",
                "https://ui.example.com?a=1", "https://ui.example.com#x",
                        "https://user@ui.example.com", "https://", "not a url"
            })
    void refused(String input) {
        SetupException e = assertThrows(SetupException.class, () -> PublicUrl.parse(input));
        assertEquals(SetupException.Reason.INVALID, e.reason());
    }

    @Test
    void whatFollowsFromIt() {
        PublicUrl url = PublicUrl.parse("https://ui.example.com:8443");
        assertEquals("ui.example.com", url.relyingPartyId());
        assertEquals(
                "https://ui.example.com:8443/login/oauth2/code/{registrationId}",
                url.redirectUriTemplate());
    }
}
