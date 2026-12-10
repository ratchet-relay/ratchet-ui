/** The largest certificate, key or bundle the backend takes. */
export const MAX_UPLOAD_BYTES = 64 * 1024;

/** The command that turns a key into unencrypted PKCS#8, the one form taken. */
export const CONVERT_KEY = "openssl pkcs8 -topk8 -nocrypt -in key.pem -out key-pkcs8.pem";

/** What is wrong with a certificate file's text, or null: it must hold a PEM certificate. */
export function certificateProblem(text: string): string | null {
    if (text.includes("PRIVATE KEY")) {
        return "This file holds a private key. Give the certificate here, and the key below.";
    }

    return text.includes("-----BEGIN CERTIFICATE-----")
        ? null
        : "No PEM certificate in this file (BEGIN CERTIFICATE).";
}

/**
 * What is wrong with a key file's text, or null. Taken: unencrypted PKCS#8 (BEGIN PRIVATE KEY);
 * an encrypted key or the older EC and RSA forms are refused here, with the command that converts
 * them (`f1.md` section 16, point 4).
 */
export function keyProblem(text: string): string | null {
    if (text.includes("-----BEGIN ENCRYPTED PRIVATE KEY-----")) {
        return `This key is encrypted. Convert it with: ${CONVERT_KEY}`;
    }

    if (
        text.includes("-----BEGIN EC PRIVATE KEY-----") ||
        text.includes("-----BEGIN RSA PRIVATE KEY-----")
    ) {
        return `This key is not PKCS#8. Convert it with: ${CONVERT_KEY}`;
    }

    return text.includes("-----BEGIN PRIVATE KEY-----")
        ? null
        : "No PEM private key in this file (BEGIN PRIVATE KEY).";
}

/** A file's bytes in base64, as the backend takes a PKCS#12 bundle. */
export async function base64Of(file: File): Promise<string> {
    const bytes = new Uint8Array(await file.arrayBuffer());
    let text = "";

    for (const byte of bytes) {
        text += String.fromCharCode(byte);
    }

    return btoa(text);
}
