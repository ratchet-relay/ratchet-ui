/** A new key pair made with WebCrypto, its private key as PKCS#8 PEM. */
export async function keyPair(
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
