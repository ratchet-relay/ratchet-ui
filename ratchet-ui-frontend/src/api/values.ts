/**
 * `GET /api/setup` `mode`: `InstallState`. The values in this file come as plain strings (the
 * OpenAPI document types them `string`); each type is kept by hand after the Java type it names.
 * `cluster`: setup mode ended, the first cluster not added yet; the app runs as when `done`.
 */
export type InstallMode = "setup" | "cluster" | "done";

/** A setup step's `id`: `SetupStep`. */
export type SetupStepId =
    | "token"
    | "masterKey"
    | "authentication"
    | "smtp"
    | "firstAccount"
    | "registration"
    | "recovery"
    | "unlock";

/** A setup step's `state`: `StepState`. */
export type StepState = "todo" | "done" | "preset";

/**
 * `GET /api/setup` `blocked`: `Blocked`. Why the UI serves nothing but the setup status: its
 * database or master key cannot be used (fixed in the environment, then a restart).
 */
export type Blocked =
    | "databaseUnreachable"
    | "databaseAuthFailed"
    | "databaseNotFound"
    | "databaseTooOld"
    | "cannotCreateTables"
    | "migrationFailed"
    | "databaseError"
    | "masterKeyInvalid"
    | "masterKeyWrong";

/** `GET /api/setup/environment` `certificate.warnings`: `TlsWarning`. */
export type TlsWarning = "selfSigned" | "privateIssuer" | "expiresSoon" | "notInCertificate";

/**
 * A login method's or sign-in method's `logo`: `ProviderLogo`. Display only: Google is an OIDC
 * method whose issuer is `accounts.google.com`. Null for local accounts and passkeys.
 */
export type ProviderLogo = "github" | "google" | "oidc";

/** A login method's `kind`: `LoginMethodKind`. */
export type LoginMethodKind = "oidc" | "github" | "local" | "passkey";

/** The mail settings' `security`: `SmtpSecurity`. */
export type SmtpSecurity = "starttls" | "tls" | "none";

/** `GET /api/session` `state`, and a user's state elsewhere: `UserState`. */
export type UserState = "pending" | "active" | "disabled";

/** An audit event's `outcome`: `AuditOutcome`. */
export type AuditOutcome = "ok" | "denied" | "failed" | "pending";

/** A banner's `kind`: `BannerKind`. */
export type BannerKind = "issuerExpiring" | "issuerExpired" | "recoveryRun" | "adminLost";

/** An `adminLost` banner's `cause`: `AdminLostCause`. */
export type AdminLostCause = "dropped" | "stale";

/** The registration mode (`GET /api/setup/registration` `mode`): `RegistrationMode`. */
export type RegistrationMode = "open" | "approval";

/**
 * A cluster's `mode`: `ClusterMode`. `uploaded`: each user uploads a certificate and key from the
 * company's CA; `issued`: each user enrolls theirs, and the UI's intermediate CA issues short-lived
 * session certificates for it.
 */
export type ClusterMode = "uploaded" | "issued";

/** A cluster's `state`: `ClusterState`. `pending`: an issued cluster its creator has not finished. */
export type ClusterState = "active" | "pending";

/**
 * A node's `health`, its own health's `state` and the cluster's `worst`: the SDK's `HealthState`.
 * `unknown`: the answering node has no recent report from that node.
 */
export type HealthState = "ok" | "degraded" | "unhealthy" | "unknown";

/** Why a node is not OK (`reasons` of a node's health): the SDK's `HealthReason`. */
export type HealthReason = "extensionMissing" | "applyStopped" | "groupNotOpen";

/** `/me`'s `can.acls` and an ACL table's `view`: all rules, those a topic admin covers, or own. */
export type AclView = "all" | "scoped" | "own";

/** Where an intermediate CA's key is kept (`IssuerKeyStore`). */
export type IssuerKeyStore = "database" | "pkcs11";

/** A setting's `source`: `SettingSource`. */
export type SettingSource = "builtIn" | "property" | "admin";

/** A new topic's `encryption` (`TopicSpec.Encryption`); left out, the server's default. */
export type TopicEncryption = "serverDefault" | "on" | "off";

/** A topic setting a change names (`changed`, `reductions`): the SDK's `TopicSetting`. */
export type TopicSetting = "retention" | "maxMessageBytes" | "segmentBytes";

/** What adding a node waits for (`waitFor`): until it is a member (the default) or votes. */
export type WaitFor = "member" | "voter";

/**
 * What a publish answers (`result`): the SDK's `PublishResult`. `duplicate` only for an id the same
 * transaction already holds.
 */
export type PublishResult = "published" | "duplicate";

/**
 * Every problem `reason`: `RefusedException.Reason`, `SignInRefusedException.Reason`,
 * `SetupException.Reason`, `DatabaseOpenException.Reason`, `Blocked` and the literals of `ApiExceptionHandler`, `SetupModeFilter` and
 * `RecoveryModeFilter`.
 */
export const REASONS = [
    "alreadyDone",
    "cannotCreateTables",
    "certificateExpired",
    "certificateInvalid",
    "challengeInvalid",
    "clusterPending",
    "codeWrong",
    "confirmReduction",
    "conflict",
    "connectionFailed",
    "csrfToken",
    "databaseAuthFailed",
    "databaseError",
    "databaseNotFound",
    "databaseTooOld",
    "databaseUnreachable",
    "denied",
    "disabled",
    "domain",
    "emailNotVerified",
    "emailTaken",
    "exists",
    "expired",
    "firstAccount",
    "goneAfterCreate",
    "identityInUse",
    "invalid",
    "issuerExpired",
    "issuerInvalid",
    "issuerKeyMismatch",
    "issuerUnavailable",
    "keyMismatch",
    "keyStoreUnavailable",
    "lastMethod",
    "lastUnlockMethod",
    "limited",
    "locked",
    "locksYouOut",
    "mailRequired",
    "masterKeyInvalid",
    "masterKeyWrong",
    "methodOff",
    "migrationFailed",
    "noCertificate",
    "noIssuer",
    "noLocalAccount",
    "noSpiffeId",
    "noUnlockMethod",
    "nodeHoldsMemberList",
    "notAdmin",
    "notAllowed",
    "notAvailable",
    "notFound",
    "nothingToConfirm",
    "notRecovering",
    "notSignedIn",
    "notYetValid",
    "outOfOrder",
    "outsideTrustDomain",
    "preset",
    "recovery",
    "rejected",
    "retry",
    "self",
    "serverError",
    "setup",
    "signatureInvalid",
    "smtpFailed",
    "staleVersion",
    "state",
    "timeout",
    "tlsRefused",
    "tokenInvalid",
    "unlockFailed",
    "untrustedCertificate",
    "webauthnFailed",
    "wrongCredentials",
] as const;

/** A problem `reason` the backend sends. */
export type Reason = (typeof REASONS)[number];
