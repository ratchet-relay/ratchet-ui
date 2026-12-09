/**
 * The JSON form of WebAuthn options, as the backend sends them (binary values as base64url). This
 * file is the browser's half of the passkey ceremonies: the credential goes back in the same form,
 * with the PRF output in a field of its own, so the secret never travels inside the credential.
 */
export type OptionsJson = Record<string, unknown>;

/** A credential in JSON form, without its PRF output. */
export type CredentialJson = Record<string, unknown>;

/** What a ceremony gave: the credential, and the PRF output when the authenticator made one. */
export interface CeremonyResult {
    credential: CredentialJson;
    prf: string | null;
}

/** Why the browser refused a ceremony: its certificate is not trusted, or any other reason. */
export type PasskeyFailure = "failedCert" | "failed";

/** Base64url (no padding) of bytes. */
export function toBase64Url(bytes: ArrayBuffer | ArrayBufferView): string {
    const view =
        bytes instanceof ArrayBuffer
            ? new Uint8Array(bytes)
            : new Uint8Array(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    let text = "";

    for (const b of view) {
        text += String.fromCharCode(b);
    }

    return btoa(text).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}

/** The bytes of base64url text (padding optional). */
export function fromBase64Url(text: string): Uint8Array<ArrayBuffer> {
    const plain = text.replaceAll("-", "+").replaceAll("_", "/");
    const binary = atob(plain + "=".repeat((4 - (plain.length % 4)) % 4));
    const bytes = new Uint8Array(binary.length);

    for (let i = 0; i < binary.length; i++) {
        bytes[i] = binary.charCodeAt(i);
    }

    return bytes;
}

function text(value: unknown): string {
    if (typeof value !== "string") {
        throw new Error("WebAuthn options: a base64url value is missing");
    }

    return value;
}

function descriptors(list: unknown): PublicKeyCredentialDescriptor[] | undefined {
    if (!Array.isArray(list)) {
        return undefined;
    }

    return list.map((d: { id: unknown; type?: string; transports?: string[] }) => ({
        type: "public-key",
        id: fromBase64Url(text(d.id)),
        ...(d.transports === undefined
            ? {}
            : { transports: d.transports as AuthenticatorTransport[] }),
    }));
}

/** The extensions with a PRF salt (`prf.eval.first`) turned into bytes. */
function extensions(json: unknown): AuthenticationExtensionsClientInputs | undefined {
    if (json === null || typeof json !== "object") {
        return undefined;
    }

    const { prf, ...rest } = json as { prf?: { eval?: { first?: unknown } } };

    if (prf?.eval?.first === undefined) {
        return { ...rest, ...(prf === undefined ? {} : { prf: {} }) };
    }

    return { ...rest, prf: { eval: { first: fromBase64Url(text(prf.eval.first)) } } };
}

/** Creation options for `navigator.credentials.create`, from their JSON form. */
export function creationOptions(json: OptionsJson): PublicKeyCredentialCreationOptions {
    const user = json.user as { id: unknown; name: string; displayName: string };
    const { excludeCredentials, extensions: ext, challenge, ...rest } = json;
    return {
        ...(rest as unknown as PublicKeyCredentialCreationOptions),
        challenge: fromBase64Url(text(challenge)),
        user: { ...user, id: fromBase64Url(text(user.id)) },
        excludeCredentials: descriptors(excludeCredentials) ?? [],
        extensions: extensions(ext),
    };
}

/** Request options for `navigator.credentials.get`, from their JSON form. */
export function requestOptions(json: OptionsJson): PublicKeyCredentialRequestOptions {
    const { allowCredentials, extensions: ext, challenge, ...rest } = json;
    return {
        ...(rest as unknown as PublicKeyCredentialRequestOptions),
        challenge: fromBase64Url(text(challenge)),
        allowCredentials: descriptors(allowCredentials) ?? [],
        extensions: extensions(ext),
    };
}

/** The PRF output's first value, or null when the authenticator gave none. */
function prfOutput(credential: PublicKeyCredential): string | null {
    const first = credential.getClientExtensionResults().prf?.results?.first;
    return first === undefined ? null : toBase64Url(first);
}

/** The extension results in JSON form, without the PRF output (a secret). */
function extensionResults(credential: PublicKeyCredential): Record<string, unknown> {
    const results = credential.getClientExtensionResults();
    const out: Record<string, unknown> = {};

    if (results.credProps !== undefined) {
        out.credProps = results.credProps;
    }

    if (results.prf?.enabled !== undefined) {
        out.prf = { enabled: results.prf.enabled };
    }

    return out;
}

/** The answer's response in JSON form, for either ceremony. */
function responseJson(response: AuthenticatorResponse): Record<string, unknown> {
    const out: Record<string, unknown> = { clientDataJSON: toBase64Url(response.clientDataJSON) };

    if ("attestationObject" in response) {
        const attestation = response as AuthenticatorAttestationResponse;
        out.attestationObject = toBase64Url(attestation.attestationObject);
        out.transports = attestation.getTransports();
        return out;
    }

    const assertion = response as AuthenticatorAssertionResponse;
    out.authenticatorData = toBase64Url(assertion.authenticatorData);
    out.signature = toBase64Url(assertion.signature);

    if (assertion.userHandle !== null) {
        out.userHandle = toBase64Url(assertion.userHandle);
    }

    return out;
}

/** A credential as the backend reads it, and its PRF output apart. */
export function result(credential: PublicKeyCredential): CeremonyResult {
    return {
        credential: {
            id: credential.id,
            rawId: toBase64Url(credential.rawId),
            type: credential.type,
            authenticatorAttachment: credential.authenticatorAttachment,
            response: responseJson(credential.response),
            clientExtensionResults: extensionResults(credential),
        },
        prf: prfOutput(credential),
    };
}

/** Makes a passkey from the backend's creation options. */
export async function create(options: OptionsJson): Promise<CeremonyResult> {
    const credential = await navigator.credentials.create({ publicKey: creationOptions(options) });
    return result(asPublicKey(credential));
}

/** Uses a passkey with the backend's request options (a PRF salt included when they hold one). */
export async function get(options: OptionsJson): Promise<CeremonyResult> {
    const credential = await navigator.credentials.get({ publicKey: requestOptions(options) });
    return result(asPublicKey(credential));
}

function asPublicKey(credential: Credential | null): PublicKeyCredential {
    if (credential === null || !("rawId" in credential)) {
        throw new DOMException("No passkey was given", "NotAllowedError");
    }

    return credential as PublicKeyCredential;
}

/**
 * Whether an error came from the browser's WebAuthn ceremony (it refused, or the user canceled),
 * not from the backend.
 */
export function isBrowserRefusal(error: unknown): error is DOMException {
    return error instanceof DOMException;
}

/**
 * Why the browser refused: `failedCert` only for a `NotAllowedError` whose message names TLS
 * certificate errors (Chromium says so); `failed` for every other refusal (cancel, timeout, other
 * browsers).
 */
export function failureOf(error: DOMException): PasskeyFailure {
    return error.name === "NotAllowedError" && /certificate/i.test(error.message)
        ? "failedCert"
        : "failed";
}
