package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.model.setting.AccessSetting;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Every {@code ratchet.ui.*} property but {@code ratchet.ui.master-key.source} (see {@link
 * MasterKeyConfiguration}). Environment variables use Spring's relaxed names: {@code
 * RATCHET_UI_DB_URL} for {@code ratchet.ui.db.url}. A value that presets what the wizard or the
 * admins set otherwise is kept as given (null when not set); its reader checks it, treats a blank
 * as not set, and stops the start when it is not valid.
 *
 * @param dataDir the data directory ({@code data-dir}): bootstrap file, SQLite database, key file
 * @param publicUrl the UI's public URL (preset of wizard step 2)
 * @param db the database (preset of step 3)
 * @param masterKey the master key itself, base64 of 32 bytes, with {@code master-key.source=
 *     environment}
 * @param allowedDomains the e-mail domains that may sign in through OIDC and GitHub (preset)
 * @param passphrase the unlock passphrases
 * @param cluster calls to clusters
 * @param rights the rights cache
 * @param admin the UI admins' proof
 * @param cert the users' certificates
 * @param registration registration (preset)
 * @param recovery recovery (preset)
 * @param github where GitHub is
 * @param login the login methods (presets of step 5)
 * @param smtp the mail server (preset of step 8)
 */
@ConfigurationProperties(RatchetUiConfiguration.PREFIX)
public record RatchetUiConfiguration(
        @DefaultValue("data") String dataDir,
        String publicUrl,
        @DefaultValue Db db,
        String masterKey,
        List<String> allowedDomains,
        @DefaultValue Passphrase passphrase,
        @DefaultValue Cluster cluster,
        @DefaultValue Rights rights,
        @DefaultValue Admin admin,
        @DefaultValue Cert cert,
        @DefaultValue Registration registration,
        @DefaultValue Recovery recovery,
        @DefaultValue GitHub github,
        @DefaultValue Login login,
        @DefaultValue Smtp smtp) {

    /** The prefix of every property. */
    public static final String PREFIX = "ratchet.ui";

    /**
     * The preset of an access setting, as given.
     *
     * @param setting the setting
     * @return the value, null when not set
     */
    public String accessPreset(AccessSetting setting) {
        return switch (setting) {
            case IDLE_CLOSE -> cluster.idleCloseSeconds();
            case RIGHTS_CACHE -> rights.cacheSeconds();
            case ADMIN_PROOF -> admin.proofHours();
            case CERT_EXPIRY_WARNING_DAYS -> cert.expiryWarningDays();
        };
    }

    @Override
    public String toString() {
        return "RatchetUiConfiguration{dataDir=" + dataDir + ", publicUrl=" + publicUrl + "}";
    }

    /**
     * {@code ratchet.ui.db.*}.
     *
     * @param kind {@code sqlite} or {@code postgresql}
     * @param url the JDBC URL
     * @param username the user (PostgreSQL)
     * @param password the password (PostgreSQL)
     */
    public record Db(String kind, String url, String username, String password) {

        @Override
        public String toString() {
            return "Db{kind=" + kind + ", url=" + url + ", password=(hidden)}";
        }
    }

    /**
     * {@code ratchet.ui.passphrase.*}.
     *
     * @param kdf the Argon2id parameters for new passphrases ({@code m=KiB,t=iterations,p=lanes})
     */
    public record Passphrase(@DefaultValue("m=65536,t=3,p=1") String kdf) {}

    /**
     * {@code ratchet.ui.cluster.*}.
     *
     * @param changeWait how long a replicated change is waited for before answering 202
     * @param idleCloseSeconds the idle time after which a pooled client closes (preset)
     */
    public record Cluster(@DefaultValue("30s") Duration changeWait, String idleCloseSeconds) {}

    /**
     * {@code ratchet.ui.rights.*}.
     *
     * @param cacheSeconds how long a user's rights on a cluster are cached (preset)
     */
    public record Rights(String cacheSeconds) {}

    /**
     * {@code ratchet.ui.admin.*}.
     *
     * @param proofHours how long a stored proof of admin on {@code *} counts (preset)
     */
    public record Admin(String proofHours) {}

    /**
     * {@code ratchet.ui.cert.*}.
     *
     * @param expiryWarningDays how many days before its end a certificate shows as expiring
     *     (preset)
     */
    public record Cert(String expiryWarningDays) {}

    /**
     * {@code ratchet.ui.registration.*}.
     *
     * @param mode {@code open} or {@code approval} (preset)
     */
    public record Registration(String mode) {}

    /**
     * {@code ratchet.ui.recovery.*}.
     *
     * @param clearAdminsDefault whether recovery offers to clear the UI admins (preset)
     */
    public record Recovery(String clearAdminsDefault) {}

    /**
     * {@code ratchet.ui.github.*}: GitHub's endpoints, for GitHub Enterprise or a test double.
     *
     * @param authorizationUri the authorization endpoint
     * @param tokenUri the token endpoint
     * @param apiUri the API
     */
    public record GitHub(
            @DefaultValue("https://github.com/login/oauth/authorize") String authorizationUri,
            @DefaultValue("https://github.com/login/oauth/access_token") String tokenUri,
            @DefaultValue("https://api.github.com") String apiUri) {}

    /**
     * {@code ratchet.ui.login.*}: login methods set by properties.
     *
     * @param oidc OIDC methods ({@code login.oidc[0].*})
     * @param github the GitHub method, null when not set
     * @param local whether local accounts are on
     * @param passkey whether passkey sign-in is on
     */
    public record Login(
            List<Method> oidc,
            Method github,
            @DefaultValue("false") boolean local,
            @DefaultValue("false") boolean passkey) {

        /**
         * One login method as set.
         *
         * @param slug the slug (from the name when not set)
         * @param name the name shown
         * @param issuer the OIDC issuer
         * @param clientId the client id
         * @param clientSecret the client secret
         * @param verifiesEmail whether the provider's addresses count as verified (OIDC)
         * @param enabled whether it is on (default on)
         */
        public record Method(
                String slug,
                String name,
                String issuer,
                String clientId,
                String clientSecret,
                Boolean verifiesEmail,
                Boolean enabled) {

            @Override
            public String toString() {
                return "Method{slug=" + slug + ", clientSecret=(hidden)}";
            }
        }
    }

    /**
     * {@code ratchet.ui.smtp.*}.
     *
     * @param enabled whether mail goes out
     * @param host the SMTP server
     * @param port its port
     * @param security {@code starttls}, {@code tls} or {@code none}
     * @param userName the sign-in
     * @param password the password
     * @param from the from address
     */
    public record Smtp(
            Boolean enabled,
            String host,
            Integer port,
            String security,
            String userName,
            String password,
            String from) {

        @Override
        public String toString() {
            return "Smtp{host=" + host + ", password=(hidden)}";
        }
    }
}
