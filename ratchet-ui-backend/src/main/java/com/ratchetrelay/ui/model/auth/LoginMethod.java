package com.ratchetrelay.ui.model.auth;

import com.ratchetrelay.ui.service.LoginMethodService;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A login method as shown and used; never holds the client secret (see {@link
 * LoginMethodService#clientSecret}).
 */
public final class LoginMethod {

    /** The slug of the local accounts method. */
    public static final String LOCAL_SLUG = "local";

    /** The slug of the passkey method (there is one at most). */
    public static final String PASSKEY_SLUG = "passkey";

    /** The default slug of the GitHub method. */
    public static final String GITHUB_SLUG = "github";

    private static final Pattern SLUG = Pattern.compile("[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?");

    private final String slug;
    private final LoginMethodKind kind;
    private final String displayName;
    private final String clientId;
    private final String issuer;
    private final boolean verifiesEmail;
    private final boolean enabled;
    private final boolean preset;
    private final boolean hasClientSecret;

    private LoginMethod(Builder b) {
        this.slug = Objects.requireNonNull(b.slug, "slug");
        this.kind = Objects.requireNonNull(b.kind, "kind");
        this.displayName = Objects.requireNonNull(b.displayName, "displayName");
        this.clientId = b.clientId;
        this.issuer = b.issuer;
        this.verifiesEmail = b.verifiesEmail;
        this.enabled = b.enabled;
        this.preset = b.preset;
        this.hasClientSecret = b.hasClientSecret;
    }

    /**
     * Starts a login method.
     *
     * @param slug its slug
     * @param kind its kind
     * @param displayName the name on the sign-in page
     * @return a builder
     */
    public static Builder builder(String slug, LoginMethodKind kind, String displayName) {
        return new Builder(slug, kind, displayName);
    }

    /**
     * Checks a slug: lower-case letters, digits and {@code -}, 1 to 40, starting and ending with a
     * letter or digit. It is part of the redirect URI registered at the provider.
     *
     * @param slug the slug
     * @return the slug
     * @throws IllegalArgumentException when not valid
     */
    public static String checkSlug(String slug) {
        if (slug == null || !SLUG.matcher(slug).matches()) {
            throw new IllegalArgumentException(
                    "the slug must be 1 to 40 lower-case letters, digits and -, "
                            + "starting and ending with a letter or digit");
        }

        return slug;
    }

    /**
     * A slug made from a display name: {@code Corporate SSO} gives {@code corporate-sso}.
     *
     * @param name the display name
     * @return the slug, empty when the name has no letters or digits
     */
    public static Optional<String> slugFrom(String name) {
        if (name == null) {
            return Optional.empty();
        }

        String s =
                name.toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", "-")
                        .replaceAll("^-+|-+$", "");

        if (s.length() > 40) {
            s = s.substring(0, 40).replaceAll("-+$", "");
        }

        return s.isEmpty() ? Optional.empty() : Optional.of(s);
    }

    /**
     * @return the slug: in {@code /oauth2/authorization/<slug>} and {@code
     *     /login/oauth2/code/<slug>}
     */
    public String slug() {
        return slug;
    }

    /**
     * @return the kind
     */
    public LoginMethodKind kind() {
        return kind;
    }

    /**
     * @return the name on the sign-in page
     */
    public String displayName() {
        return displayName;
    }

    /**
     * @return the OAuth client id (not for local)
     */
    public Optional<String> clientId() {
        return Optional.ofNullable(clientId);
    }

    /**
     * @return the OIDC issuer (OIDC only)
     */
    public Optional<String> issuer() {
        return Optional.ofNullable(issuer);
    }

    /**
     * Whether this provider's e-mail addresses count as verified when it sends no {@code
     * email_verified} (OIDC only). On, the provider can sign in as any user whose address it hands
     * out.
     *
     * @return the switch
     */
    public boolean verifiesEmail() {
        return verifiesEmail;
    }

    /**
     * @return whether users can sign in with it
     */
    public boolean enabled() {
        return enabled;
    }

    /**
     * @return whether a property or environment variable sets it (the UI does not change it)
     */
    public boolean preset() {
        return preset;
    }

    /**
     * @return whether a client secret is set (never the secret itself)
     */
    public boolean hasClientSecret() {
        return hasClientSecret;
    }

    @Override
    public String toString() {
        return "LoginMethod{"
                + slug
                + " "
                + kind.id()
                + (enabled ? "" : " disabled")
                + (preset ? " preset" : "")
                + "}";
    }

    /** Builds a {@link LoginMethod}. */
    public static final class Builder {

        private final String slug;
        private final LoginMethodKind kind;
        private final String displayName;
        private String clientId;
        private String issuer;
        private boolean verifiesEmail;
        private boolean enabled = true;
        private boolean preset;
        private boolean hasClientSecret;

        private Builder(String slug, LoginMethodKind kind, String displayName) {
            this.slug = slug;
            this.kind = kind;
            this.displayName = displayName;
        }

        /**
         * @param value the OAuth client id
         * @return this builder
         */
        public Builder clientId(String value) {
            this.clientId = value;
            return this;
        }

        /**
         * @param value the OIDC issuer
         * @return this builder
         */
        public Builder issuer(String value) {
            this.issuer = value;
            return this;
        }

        /**
         * @param value see {@link LoginMethod#verifiesEmail()}
         * @return this builder
         */
        public Builder verifiesEmail(boolean value) {
            this.verifiesEmail = value;
            return this;
        }

        /**
         * @param value whether users can sign in with it; default true
         * @return this builder
         */
        public Builder enabled(boolean value) {
            this.enabled = value;
            return this;
        }

        /**
         * @param value whether a preset sets it
         * @return this builder
         */
        public Builder preset(boolean value) {
            this.preset = value;
            return this;
        }

        /**
         * @param value whether a client secret is set
         * @return this builder
         */
        public Builder hasClientSecret(boolean value) {
            this.hasClientSecret = value;
            return this;
        }

        /**
         * @return the login method
         */
        public LoginMethod build() {
            return new LoginMethod(this);
        }
    }
}
