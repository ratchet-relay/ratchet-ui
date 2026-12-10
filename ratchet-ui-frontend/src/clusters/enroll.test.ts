import { describe, expect, it } from "vitest";
import { fromBase64Url, KeyRefused, signerOf, toBase64Url } from "./enroll";

/** A new key pair, its private key as PKCS#8 PEM. */
async function keyPair(
    algorithm: RsaHashedKeyGenParams | EcKeyGenParams | Algorithm,
): Promise<{ pem: string; publicKey: CryptoKey }> {
    const pair = (await crypto.subtle.generateKey(algorithm, true, [
        "sign",
        "verify",
    ])) as CryptoKeyPair;
    const der = await crypto.subtle.exportKey("pkcs8", pair.privateKey);
    const base64 = btoa(String.fromCharCode(...new Uint8Array(der)));
    const lines = base64.match(/.{1,64}/g)?.join("\n") ?? "";
    return {
        pem: `-----BEGIN PRIVATE KEY-----\n${lines}\n-----END PRIVATE KEY-----\n`,
        publicKey: pair.publicKey,
    };
}

const DATA = new Uint8Array([1, 2, 3, 4, 5]);

describe("signerOf", () => {
    it.each([
        ["ES256", { name: "ECDSA", namedCurve: "P-256" }, { name: "ECDSA", hash: "SHA-256" }],
        ["ES384", { name: "ECDSA", namedCurve: "P-384" }, { name: "ECDSA", hash: "SHA-384" }],
        ["EdDSA", { name: "Ed25519" }, { name: "Ed25519" }],
    ])("signs with a %s key", async (algorithm, generate, verify) => {
        const { pem, publicKey } = await keyPair(generate);

        const signer = await signerOf(pem);

        expect(signer.algorithm).toBe(algorithm);
        const signature = await signer.sign(DATA);
        expect(await crypto.subtle.verify(verify, publicKey, signature, DATA)).toBe(true);
    });

    it("signs with an RSA key", async () => {
        const { pem } = await keyPair({
            name: "RSASSA-PKCS1-v1_5",
            modulusLength: 2048,
            publicExponent: new Uint8Array([1, 0, 1]),
            hash: "SHA-256",
        });

        expect((await signerOf(pem)).algorithm).toBe("RS256");
    });

    it("refuses a key of a curve the backend does not take", async () => {
        const { pem } = await keyPair({ name: "ECDSA", namedCurve: "P-521" });

        await expect(signerOf(pem)).rejects.toBeInstanceOf(KeyRefused);
    });

    it("refuses a file with no private key", async () => {
        await expect(signerOf("nothing here")).rejects.toThrow(/No PEM private key/);
    });
});

describe("base64url", () => {
    it("goes both ways, with no padding", () => {
        const bytes = new Uint8Array([251, 255, 0, 62, 63]);

        const text = toBase64Url(bytes.buffer);

        expect(text).toBe("-_8APj8");
        expect([...fromBase64Url(text)]).toEqual([...bytes]);
    });
});
