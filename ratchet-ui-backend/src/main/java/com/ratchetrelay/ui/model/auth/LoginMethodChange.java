package com.ratchetrelay.ui.model.auth;

import java.util.Optional;

/**
 * What to create, or what to change in a login method. A value left out keeps the current one
 * (update) or takes the default (create). Holds the client secret on its way in: {@link
 * #toString()} hides it.
 */
public final class LoginMethodChange {

    private final String slug;
    private final LoginMethodKind kind;
    private final String displayName;
    private final String clientId;
    private final String clientSecret;
    private final String issuer;
    private final Boolean verifiesEmail;
    private final Boolean enabled;

    private LoginMethodChange(Builder b) {
        this.slug = b.slug;
        this.kind = b.kind;
        this.displayName = b.displayName;
        this.clientId = b.clientId;
        this.clientSecret = b.clientSecret;
        this.issuer = b.issuer;
        this.verifiesEmail = b.verifiesEmail;
        this.enabled = b.enabled;
    }

    /**
     * @return a builder with nothing set
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return the slug; on create, default from the name (OIDC), {@code github} or {@code local}
     */
    public Optional<String> slug() {
        return Optional.ofNullable(slug);
    }

    /**
     * @return the kind; needed on create, fixed after
     */
    public Optional<LoginMethodKind> kind() {
        return Optional.ofNullable(kind);
    }

    /**
     * @return the name on the sign-in page
     */
    public Optional<String> displayName() {
        return Optional.ofNullable(displayName);
    }

    /**
     * @return the OAuth client id
     */
    public Optional<String> clientId() {
        return Optional.ofNullable(clientId);
    }

    /**
     * @return the OAuth client secret; left out on update keeps the stored one
     */
    public Optional<String> clientSecret() {
        return Optional.ofNullable(clientSecret);
    }

    /**
     * @return the OIDC issuer
     */
    public Optional<String> issuer() {
        return Optional.ofNullable(issuer);
    }

    /**
     * @return see {@link LoginMethod#verifiesEmail()}
     */
    public Optional<Boolean> verifiesEmail() {
        return Optional.ofNullable(verifiesEmail);
    }

    /**
     * @return whether users can sign in with it
     */
    public Optional<Boolean> enabled() {
        return Optional.ofNullable(enabled);
    }

    @Override
    public String toString() {
        return "LoginMethodChange{slug="
                + slug
                + ", kind="
                + kind
                + ", clientSecret="
                + (clientSecret == null ? "unchanged" : "(hidden)")
                + "}";
    }

    /** Builds a {@link LoginMethodChange}. */
    public static final class Builder {

        private String slug;
        private LoginMethodKind kind;
        private String displayName;
        private String clientId;
        private String clientSecret;
        private String issuer;
        private Boolean verifiesEmail;
        private Boolean enabled;

        private Builder() {}

        /**
         * @param value the slug
         * @return this builder
         */
        public Builder slug(String value) {
            this.slug = value;
            return this;
        }

        /**
         * @param value the kind
         * @return this builder
         */
        public Builder kind(LoginMethodKind value) {
            this.kind = value;
            return this;
        }

        /**
         * @param value the name on the sign-in page
         * @return this builder
         */
        public Builder displayName(String value) {
            this.displayName = value;
            return this;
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
         * @param value the OAuth client secret
         * @return this builder
         */
        public Builder clientSecret(String value) {
            this.clientSecret = value;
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
        public Builder verifiesEmail(Boolean value) {
            this.verifiesEmail = value;
            return this;
        }

        /**
         * @param value whether users can sign in with it
         * @return this builder
         */
        public Builder enabled(Boolean value) {
            this.enabled = value;
            return this;
        }

        /**
         * @return the change
         */
        public LoginMethodChange build() {
            return new LoginMethodChange(this);
        }
    }
}
