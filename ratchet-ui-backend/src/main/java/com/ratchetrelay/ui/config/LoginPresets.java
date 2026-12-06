package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.model.auth.LoginMethod;
import com.ratchetrelay.ui.model.auth.LoginMethodKind;
import com.ratchetrelay.ui.security.impl.OidcDiscoveryImpl;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.bind.BindResult;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * The login methods set by properties or environment variables (wizard step 5 as a preset), checked
 * at start: a bad one stops the start. Kept in memory only; their secrets never reach the database.
 *
 * <ul>
 *   <li>{@code
 *       ratchet.ui.login.oidc[N].slug|name|issuer|client-id|client-secret|verifies-email|enabled}
 *   <li>{@code ratchet.ui.login.github.slug|name|client-id|client-secret|enabled}
 *   <li>{@code ratchet.ui.login.local=true}
 *   <li>{@code ratchet.ui.login.passkey=true}: passkey sign-in (off unless set here or in the
 *       wizard)
 * </ul>
 *
 * A list comes whole from one source: all properties, or all environment variables.
 */
public final class LoginPresets {

    /** The prefix of every login preset. */
    public static final String PREFIX = "ratchet.ui.login";

    private final Map<String, LoginMethod> methods;
    private final Map<String, String> secrets;

    private LoginPresets(Map<String, LoginMethod> methods, Map<String, String> secrets) {
        this.methods = Collections.unmodifiableMap(methods);
        this.secrets = Collections.unmodifiableMap(secrets);
    }

    /**
     * @return no presets
     */
    public static LoginPresets none() {
        return new LoginPresets(new LinkedHashMap<>(), new LinkedHashMap<>());
    }

    /**
     * Reads and checks the presets.
     *
     * @param environment the environment
     * @return the presets
     * @throws IllegalStateException when one is not valid (the start stops)
     */
    public static LoginPresets read(Environment environment) {
        Binder binder = Binder.get(environment);
        Map<String, LoginMethod> methods = new LinkedHashMap<>();
        Map<String, String> secrets = new LinkedHashMap<>();
        List<LoginPreset> oidc =
                binder.bind(PREFIX + ".oidc", Bindable.listOf(LoginPreset.class))
                        .orElse(new ArrayList<>());

        for (int i = 0; i < oidc.size(); i++) {
            add(methods, secrets, PREFIX + ".oidc[" + i + "]", LoginMethodKind.OIDC, oidc.get(i));
        }

        BindResult<LoginPreset> github =
                binder.bind(PREFIX + ".github", Bindable.of(LoginPreset.class));

        if (github.isBound()) {
            add(methods, secrets, PREFIX + ".github", LoginMethodKind.GITHUB, github.get());
        }

        if (binder.bind(PREFIX + ".local", Boolean.class).orElse(false)) {
            methods.put(
                    LoginMethod.LOCAL_SLUG,
                    LoginMethod.builder(
                                    LoginMethod.LOCAL_SLUG,
                                    LoginMethodKind.LOCAL,
                                    "User name and password")
                            .preset(true)
                            .build());
        }

        if (binder.bind(PREFIX + ".passkey", Boolean.class).orElse(false)) {
            methods.put(
                    LoginMethod.PASSKEY_SLUG,
                    LoginMethod.builder(
                                    LoginMethod.PASSKEY_SLUG, LoginMethodKind.PASSKEY, "Passkey")
                            .preset(true)
                            .build());
        }

        return new LoginPresets(methods, secrets);
    }

    /**
     * @return the methods by slug, in order
     */
    public Map<String, LoginMethod> methods() {
        return methods;
    }

    /**
     * A preset method's client secret.
     *
     * @param slug the slug
     * @return the secret
     */
    public Optional<String> secret(String slug) {
        return Optional.ofNullable(secrets.get(slug));
    }

    private static void add(
            Map<String, LoginMethod> methods,
            Map<String, String> secrets,
            String where,
            LoginMethodKind kind,
            LoginPreset p) {
        try {
            String slug =
                    p.slug() != null
                            ? LoginMethod.checkSlug(p.slug())
                            : kind == LoginMethodKind.GITHUB
                                    ? LoginMethod.GITHUB_SLUG
                                    : LoginMethod.slugFrom(p.name())
                                            .orElseThrow(() ->
                                                    new IllegalArgumentException(
                                                            "slug or name is needed"));

            if (slug.equals(LoginMethod.LOCAL_SLUG)) {
                throw new IllegalArgumentException("the slug \"local\" is for local accounts");
            }

            if (methods.containsKey(slug)) {
                throw new IllegalArgumentException("the slug \"" + slug + "\" is used twice");
            }

            if (blank(p.clientId()) || blank(p.clientSecret())) {
                throw new IllegalArgumentException("client-id and client-secret are needed");
            }

            String issuer =
                    kind == LoginMethodKind.OIDC ? OidcDiscoveryImpl.checkIssuer(p.issuer()) : null;
            String name =
                    !blank(p.name())
                            ? p.name().strip()
                            : kind == LoginMethodKind.GITHUB ? "GitHub" : slug;
            methods.put(
                    slug,
                    LoginMethod.builder(slug, kind, name)
                            .clientId(p.clientId().strip())
                            .issuer(issuer)
                            .verifiesEmail(
                                    kind == LoginMethodKind.OIDC
                                            && Boolean.TRUE.equals(p.verifiesEmail()))
                            .enabled(!Boolean.FALSE.equals(p.enabled()))
                            .preset(true)
                            .hasClientSecret(true)
                            .build());
            secrets.put(slug, p.clientSecret());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Cannot start: login method " + where + ": " + e.getMessage(), e);
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
