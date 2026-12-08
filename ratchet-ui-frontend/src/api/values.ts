/**
 * `GET /api/setup` `mode`: `InstallState`. The values in this file come as plain strings (the
 * OpenAPI document types them `string`); each type is kept by hand after the Java type it names.
 */
export type InstallMode = "setup" | "cluster" | "done";

/** A setup step's `id`: `SetupStep`. */
export type SetupStepId =
    | "token"
    | "tls"
    | "database"
    | "masterKey"
    | "publicUrl"
    | "authentication"
    | "smtp"
    | "firstAccount"
    | "registration"
    | "recovery"
    | "unlock"
    | "cluster";

/** A setup step's `state`: `StepState`. */
export type StepState = "todo" | "done" | "preset";

/**
 * `GET /api/setup` `blocked`: `Blocked`. Why the UI serves nothing but the setup status: its TLS
 * certificate, database or master key in force cannot be used (fixed in the environment, then a
 * restart).
 */
export type Blocked =
    | "tlsNotSet"
    | "tlsInvalid"
    | "databaseNotSet"
    | "databaseUnreachable"
    | "databaseAuthFailed"
    | "databaseNotFound"
    | "databaseTooOld"
    | "cannotCreateTables"
    | "migrationFailed"
    | "databaseError"
    | "masterKeyMissing"
    | "masterKeyInvalid"
    | "masterKeyWrong";

/** A setup variable's `source`: `VariableSource`. */
export type VariableSource = "file" | "default" | "property" | "none";

/** `GET /api/setup/config-file` `notWrittenBecause`: `NotWritten`. */
export type NotWritten = "readOnly" | "noFolder";

/** `GET /api/setup/tls` `choice`: `TlsChoice`. */
export type TlsChoice = "https" | "http";

/** `GET /api/setup/tls` `switchState`: `TlsSwitch`. */
export type TlsSwitch = "none" | "switching" | "failed";

/** A TLS certificate's `warnings`: `TlsWarning`. */
export type TlsWarning = "selfSigned" | "privateIssuer" | "expiresSoon";

/** The public URL step's `warnings`: `PublicUrlWarning`. */
export type PublicUrlWarning = "notInCertificate";

/** `GET /api/session` `state`, and a user's state elsewhere: `UserState`. */
export type UserState = "pending" | "active" | "disabled";

/** A banner's `kind`: `BannerKind`. */
export type BannerKind = "issuerExpiring" | "issuerExpired" | "recoveryRun";

/** A setting's `source`: `SettingSource`. */
export type SettingSource = "builtIn" | "property" | "admin";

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
    "clusterStep",
    "codeWrong",
    "configFileNotDeployed",
    "confirmReduction",
    "conflict",
    "connectionFailed",
    "databaseAuthFailed",
    "databaseError",
    "databaseNotFound",
    "databaseNotSet",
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
    "invalidKey",
    "invalidName",
    "invalidPort",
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
    "masterKeyInvalid",
    "masterKeyMissing",
    "masterKeyWrong",
    "methodOff",
    "migrationFailed",
    "noCertificate",
    "noDatabase",
    "noIssuer",
    "noLocalAccount",
    "noSpiffeId",
    "noUnlockMethod",
    "nodeHoldsMemberList",
    "notAdmin",
    "notAvailable",
    "notFound",
    "notRecovering",
    "notSet",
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
    "tls",
    "tlsInvalid",
    "tlsNotSet",
    "tlsRefused",
    "tokenInvalid",
    "unlockFailed",
    "untrustedCertificate",
    "webauthnFailed",
    "wrongCredentials",
] as const;

/** A problem `reason` the backend sends. */
export type Reason = (typeof REASONS)[number];
