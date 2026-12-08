package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.model.setting.AccessSetting;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Every {@code ratchet.ui.*} property. Environment variables use Spring's relaxed names: {@code
 * RATCHET_UI_DB_URL} for {@code ratchet.ui.db.url}. A value that gives the default of a UI setting
 * (one the wizard or the admins may override) or presets what the wizard sets otherwise is kept as
 * given (null when not set); its reader checks it, treats a blank as not set, and stops the start
 * when it is not valid.
 *
 * @param publicUrl the UI's public URL (preset of the wizard's public URL step)
 * @param db the database (the wizard's database step, or preset)
 * @param masterKey the master key (the wizard's master key step, or preset): base64 of 32 bytes, or
 *     {@code file:} and an absolute path to a file holding that
 * @param configFile where the config file is: set at start by {@link ConfigFileLoader}, above every
 *     other source (not an operator's property)
 * @param portPreset whether {@code server.port} is set above the config file (an environment
 *     variable, a flag or a system property), so the TLS step cannot change it: set at start by
 *     {@link ConfigFileLoader} (not an operator's property)
 * @param tls TLS (the wizard's TLS step, or preset)
 * @param allowedDomains the e-mail domains that may sign in through OIDC and GitHub (default)
 * @param passphrase the unlock passphrases
 * @param cluster calls to clusters
 * @param rights the rights cache
 * @param admin the UI admins' proof
 * @param audit the audit log
 * @param registration registration (default)
 * @param recovery recovery (default)
 * @param issuer the issuers of clusters in mode {@code issued}
 * @param github where GitHub is
 * @param login the login methods (presets of the authentication step)
 * @param smtp the mail server (preset of the SMTP step)
 * @param apiDocs the OpenAPI document and Swagger UI
 */
@ConfigurationProperties(RatchetUiConfiguration.PREFIX)
public record RatchetUiConfiguration(
    String publicUrl,
    @DefaultValue Db db,
    String masterKey,
    String configFile,
    @DefaultValue("false") boolean portPreset,
    @DefaultValue Tls tls,
    List<String> allowedDomains,
    @DefaultValue Passphrase passphrase,
    @DefaultValue Cluster cluster,
    @DefaultValue Rights rights,
    @DefaultValue Admin admin,
    @DefaultValue Audit audit,
    @DefaultValue Registration registration,
    @DefaultValue Recovery recovery,
    @DefaultValue Issuer issuer,
    @DefaultValue GitHub github,
    @DefaultValue Login login,
    @DefaultValue Smtp smtp,
    @DefaultValue ApiDocs apiDocs) {

  /** The prefix of every property. */
  public static final String PREFIX = "ratchet.ui";

  /**
   * The property of an access setting (its default), as given.
   *
   * @param setting the setting
   * @return the value, null when not set
   */
  public String accessProperty(AccessSetting setting) {
    return switch (setting) {
      case IDLE_CLOSE -> cluster.idleCloseSeconds();
      case RIGHTS_CACHE -> rights.cacheSeconds();
      case ADMIN_PROOF -> admin.proofHours();
      case SESSION_CERT_MINUTES -> issuer.sessionCertMinutes();
      case ISSUER_BANNER_DAYS -> issuer.bannerDays();
    };
  }

  @Override
  public String toString() {
    return "RatchetUiConfiguration{publicUrl=" + publicUrl + "}";
  }

  /**
   * {@code ratchet.ui.tls.*}: HTTPS served by this app, from the variables the config file names,
   * or the default ones ({@code RATCHET_UI_TLS_CERTIFICATE}, {@code RATCHET_UI_TLS_KEY}).
   *
   * @param enabled false when HTTPS ends before this app (a proxy) or nowhere: it serves HTTP; null
   *     until chosen
   * @param certificate the certificate, then its chain, PEM, or {@code file:/path}
   * @param key its private key, PEM (unencrypted), or {@code file:/path}
   */
  public record Tls(Boolean enabled, String certificate, String key) {

    @Override
    public String toString() {
      return "Tls{enabled=" + enabled + "}";
    }
  }

  /**
   * {@code ratchet.ui.db.*}: the PostgreSQL database, from the variables the config file names, or
   * {@code RATCHET_UI_DB_URL}, {@code RATCHET_UI_DB_USERNAME} and {@code RATCHET_UI_DB_PASSWORD}.
   *
   * @param url the JDBC URL, {@code jdbc:postgresql://host:port/database}
   * @param username the user
   * @param password the password, or {@code file:} and an absolute path to a file holding it
   * @param retry the wait between tries when the database in force at start cannot be opened
   */
  public record Db(
      String url, String username, String password, @DefaultValue("10s") Duration retry) {

    @Override
    public String toString() {
      return "Db{url="
          + url
          + ", username="
          + username
          + ", password=(hidden), retry="
          + retry
          + "}";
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
   * @param idleCloseSeconds the idle time after which a pooled client closes (default)
   */
  public record Cluster(@DefaultValue("30s") Duration changeWait, String idleCloseSeconds) {}

  /**
   * {@code ratchet.ui.rights.*}.
   *
   * @param cacheSeconds how long a user's rights on a cluster are cached (default)
   */
  public record Rights(String cacheSeconds) {}

  /**
   * {@code ratchet.ui.admin.*}.
   *
   * @param proofHours how long a stored proof of admin on {@code *} counts (default)
   */
  public record Admin(String proofHours) {}

  /**
   * {@code ratchet.ui.audit.*}.
   *
   * @param retentionDays how many days audit events are kept (default)
   */
  public record Audit(String retentionDays) {}

  /**
   * {@code ratchet.ui.registration.*}.
   *
   * @param mode {@code open} or {@code approval} (default)
   * @param localEmailVerification whether local accounts need a confirmed e-mail address (default;
   *     {@code true} or {@code false})
   */
  public record Registration(String mode, String localEmailVerification) {}

  /**
   * {@code ratchet.ui.recovery.*}.
   *
   * @param enabled whether this start runs recovery ({@code RATCHET_UI_RECOVERY_ENABLED=true}):
   *     read once at start, and only once setup is finished; remove it after recovery
   * @param clearAdminsDefault whether recovery offers to clear the UI admins (default)
   */
  public record Recovery(@DefaultValue("false") boolean enabled, String clearAdminsDefault) {}

  /**
   * {@code ratchet.ui.api-docs.*}: the OpenAPI document ({@code /v3/api-docs}) and Swagger UI
   * ({@code /swagger-ui.html}), for development. Off by default: the document maps every route,
   * admin and recovery ones included. {@code application.properties} hands the switch to springdoc.
   *
   * @param enabled whether both are served
   */
  public record ApiDocs(@DefaultValue("false") boolean enabled) {}

  /**
   * {@code ratchet.ui.issuer.*}: the UI's intermediate CAs (mode {@code issued}).
   *
   * @param sessionCertMinutes how long a session certificate lasts (default)
   * @param bannerDays how many days before an intermediate ends its banner shows (default)
   * @param pkcs11 the PKCS#11 token issuer keys may be kept on (off unless {@code library} is set)
   */
  public record Issuer(String sessionCertMinutes, String bannerDays, @DefaultValue Pkcs11 pkcs11) {

    /**
     * {@code ratchet.ui.issuer.pkcs11.*}: the PKCS#11 token for issuer keys, an optional add-on,
     * from {@code RATCHET_UI_ISSUER_PKCS11_LIBRARY} and the others. The JDK's PKCS#11 provider
     * picks a token by slot, not by label: give {@code slot} or {@code slotListIndex} (default:
     * index 0).
     *
     * @param library the absolute path of the token's PKCS#11 library; not set: no token
     * @param slot the slot id
     * @param slotListIndex the index in the list of slots that hold a token
     * @param pin the user PIN, or {@code file:} and an absolute path to a file holding it
     */
    public record Pkcs11(String library, String slot, String slotListIndex, String pin) {

      @Override
      public String toString() {
        return "Pkcs11{library="
            + library
            + ", slot="
            + slot
            + ", slotListIndex="
            + slotListIndex
            + "}";
      }
    }
  }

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
