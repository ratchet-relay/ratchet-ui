/**
 * `GET /api/setup` `mode`: `InstallState`. The values in this file come as plain strings (the
 * OpenAPI document types them `string`); each type is kept by hand after the Java type it names.
 */
export type InstallMode = "setup" | "cluster" | "done";

/** A setup step's `id`: `SetupStep`. */
export type SetupStepId =
    | "token"
    | "publicUrl"
    | "database"
    | "masterKey"
    | "authentication"
    | "smtp"
    | "firstAccount"
    | "registration"
    | "recovery"
    | "unlock"
    | "cluster";

/** A setup step's `state`: `StepState`. */
export type StepState = "todo" | "done" | "preset";

/** `GET /api/session` `state`, and a user's state elsewhere: `UserState`. */
export type UserState = "pending" | "active" | "disabled";

/** A banner's `kind`: `BannerKind`. */
export type BannerKind = "issuerExpiring" | "issuerExpired" | "recoveryRun";

/** A setting's `source`: `SettingSource`. */
export type SettingSource = "builtIn" | "property" | "admin";

/**
 * Every problem `reason`: `RefusedException.Reason`, `SignInRefusedException.Reason`,
 * `SetupException.Reason` and the literals of `ApiExceptionHandler`, `SetupModeFilter` and
 * `RecoveryModeFilter`.
 */
export const REASONS = [
    "alreadyDone",
    "certificateExpired",
    "certificateInvalid",
    "challengeInvalid",
    "clusterPending",
    "clusterStep",
    "codeWrong",
    "confirmReduction",
    "conflict",
    "connectionFailed",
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
    "methodOff",
    "noCertificate",
    "noIssuer",
    "noLocalAccount",
    "noSpiffeId",
    "noUnlockMethod",
    "nodeHoldsMemberList",
    "notAdmin",
    "notAvailable",
    "notFound",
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
