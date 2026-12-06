package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.config.GitHubEndpoints;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.user.AppUser;
import com.ratchetrelay.ui.service.SignInService;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A GitHub sign-in (plain OAuth2): the user from {@code GET /user} (identity: its numeric id), the
 * e-mail from {@code GET /user/emails} (the primary address; verified as GitHub says). Then {@link
 * SignInService#external} decides. JDK HTTP client: 5 s to connect, 10 s a request, 1 MiB.
 */
public final class GitHubUserLoader implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private static final Duration CONNECT = Duration.ofSeconds(5);
    private static final Duration REQUEST = Duration.ofSeconds(10);
    private static final int MAX_BYTES = 1024 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final GitHubEndpoints github;
    private final SignInService signIns;
    private final SignInGate gate;
    private final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(CONNECT)
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    public GitHubUserLoader(GitHubEndpoints github, SignInService signIns, SignInGate gate) {
        this.github = github;
        this.signIns = signIns;
        this.gate = gate;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) {
        String slug = request.getClientRegistration().getRegistrationId();
        Authentication before = SecurityContextHolder.getContext().getAuthentication();

        try {
            SignInMode mode = gate.mode(before, slug);
            String token = request.getAccessToken().getTokenValue();
            JsonNode user = get("/user", token);
            JsonNode id = user.get("id");

            if (id == null || !id.isIntegralNumber()) {
                throw failed("GitHub's /user has no numeric id");
            }

            String name = text(user, "name") != null ? text(user, "name") : text(user, "login");
            ExternalIdentity.Builder identity =
                    ExternalIdentity.builder(slug, github.provider(), id.asString())
                            .displayName(name);
            primaryEmail(identity, get("/user/emails", token));
            AppUser signedIn = signIns.external(identity.build(), mode);
            return new SignedInOAuth2User(
                    id.asString(), Sessions.authentication(signedIn, Sessions.hasSetup(before)));
        } catch (SignInRefusedException e) {
            throw OidcUserLoader.refused(e);
        }
    }

    /**
     * Sets the identity's e-mail from {@code GET /user/emails}: the primary address, verified as
     * GitHub says. No primary: no e-mail.
     *
     * @param identity the identity
     * @param emails the list GitHub gave
     * @return the identity
     */
    static ExternalIdentity.Builder primaryEmail(
            ExternalIdentity.Builder identity, JsonNode emails) {
        if (emails != null && emails.isArray()) {
            for (JsonNode e : emails) {
                if (e.path("primary").asBoolean(false) && text(e, "email") != null) {
                    return identity.email(text(e, "email"), e.path("verified").asBoolean(false));
                }
            }
        }

        return identity;
    }

    private JsonNode get(String path, String token) {
        URI uri = URI.create(github.apiUri() + path);
        HttpResponse<byte[]> response;

        try {
            response =
                    http.send(
                            HttpRequest.newBuilder(uri)
                                    .timeout(REQUEST)
                                    .header("Accept", "application/vnd.github+json")
                                    .header("X-GitHub-Api-Version", "2022-11-28")
                                    .header("User-Agent", "ratchet-ui")
                                    .header("Authorization", "Bearer " + token)
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw failed("cannot read GitHub's " + path + ": " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failed("interrupted while reading GitHub's " + path);
        }

        if (response.statusCode() != 200) {
            throw failed("GitHub's " + path + " answered HTTP " + response.statusCode());
        }

        if (response.body().length > MAX_BYTES) {
            throw failed("GitHub's " + path + " is larger than 1 MiB");
        }

        try {
            return JSON.readTree(new String(response.body(), StandardCharsets.UTF_8));
        } catch (JacksonException e) {
            throw failed("GitHub's " + path + " is not JSON");
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v != null && v.isString() && !v.asString().isBlank() ? v.asString() : null;
    }

    private static OAuth2AuthenticationException failed(String message) {
        return new OAuth2AuthenticationException(
                new OAuth2Error("github_api", message, null), message);
    }
}
