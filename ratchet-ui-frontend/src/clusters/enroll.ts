/**
 * A key this browser cannot sign with: refused before anything is sent. Enrolling (`u5.md` section
 * 3.1): the user's own key signs the backend's challenge in this browser, through WebCrypto, and
 * is never sent. The key is unencrypted PKCS#8 PEM (`pem.ts` refuses the other forms first).
 */
export class KeyRefused extends Error {}

/** A key ready to sign, with the signature's JOSE name. */
export interface Signer {
    algorithm: string;
    sign: (data: Uint8Array<ArrayBuffer>) => Promise<ArrayBuffer>;
}

interface Way {
    algorithm: string;
    key: RsaHashedImportParams | EcKeyImportParams | Algorithm;
    signature: EcdsaParams | Algorithm;
}

/** The signatures the backend takes, as WebCrypto makes them (ECDSA as r||s, as JOSE has it). */
const WAYS: readonly Way[] = [
    {
        algorithm: "ES256",
        key: { name: "ECDSA", namedCurve: "P-256" },
        signature: { name: "ECDSA", hash: "SHA-256" },
    },
    {
        algorithm: "ES384",
        key: { name: "ECDSA", namedCurve: "P-384" },
        signature: { name: "ECDSA", hash: "SHA-384" },
    },
    { algorithm: "EdDSA", key: { name: "Ed25519" }, signature: { name: "Ed25519" } },
    {
        algorithm: "RS256",
        key: { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
        signature: { name: "RSASSA-PKCS1-v1_5" },
    },
];

/**
 * Opens a PKCS#8 PEM key for signing: each kind the backend takes is tried in turn, as only the
 * right one imports.
 *
 * @throws KeyRefused for a key no kind opens (another curve, a key this browser cannot use)
 */
export async function signerOf(pem: string): Promise<Signer> {
    const der = derOf(pem);

    for (const way of WAYS) {
        try {
            const key = await crypto.subtle.importKey("pkcs8", der, way.key, false, ["sign"]);
            return {
                algorithm: way.algorithm,
                sign: (data) => crypto.subtle.sign(way.signature, key, data),
            };
        } catch {
            // Not this kind: the next.
        }
    }

    throw new KeyRefused(
        "This browser cannot sign with this key. Keys taken: EC P-256 or P-384, Ed25519, RSA.",
    );
}

/** The bytes of the PEM block `BEGIN PRIVATE KEY`. */
function derOf(pem: string): Uint8Array<ArrayBuffer> {
    const match = /-----BEGIN PRIVATE KEY-----([\s\S]*?)-----END PRIVATE KEY-----/.exec(pem);

    if (match?.[1] === undefined) {
        throw new KeyRefused("No PEM private key in this file (BEGIN PRIVATE KEY).");
    }

    return bytesOf(atob(match[1].replace(/\s/g, "")));
}

/** Text of base64url as bytes. */
export function fromBase64Url(text: string): Uint8Array<ArrayBuffer> {
    const base64 = text.replace(/-/g, "+").replace(/_/g, "/");
    return bytesOf(atob(base64 + "=".repeat((4 - (base64.length % 4)) % 4)));
}

/** Bytes as base64url, with no padding. */
export function toBase64Url(bytes: ArrayBuffer): string {
    let text = "";

    for (const byte of new Uint8Array(bytes)) {
        text += String.fromCharCode(byte);
    }

    return btoa(text).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function bytesOf(binary: string): Uint8Array<ArrayBuffer> {
    const bytes = new Uint8Array(binary.length);

    for (let i = 0; i < binary.length; i++) {
        bytes[i] = binary.charCodeAt(i);
    }

    return bytes;
}
