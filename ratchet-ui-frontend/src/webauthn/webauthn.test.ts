import { describe, expect, it } from "vitest";
import {
    creationOptions,
    failureOf,
    fromBase64Url,
    requestOptions,
    result,
    toBase64Url,
} from "./webauthn";

describe("base64url", () => {
    it("goes both ways without padding", () => {
        const bytes = new Uint8Array([0xfb, 0xff, 0x00, 0x7e]);

        expect(toBase64Url(bytes)).toBe("-_8Afg");
        expect(Array.from(fromBase64Url("-_8Afg"))).toEqual(Array.from(bytes));
    });
});

describe("the options", () => {
    it("turn the creation options' binary values into bytes", () => {
        const options = creationOptions({
            rp: { id: "ratchet.corp.example", name: "Ratchet UI" },
            user: { id: "AQI", name: "ana.ruiz", displayName: "Ana Ruiz" },
            challenge: "AwQ",
            pubKeyCredParams: [{ type: "public-key", alg: -7 }],
            excludeCredentials: [{ type: "public-key", id: "BQY", transports: ["internal"] }],
            extensions: { credProps: true, prf: {} },
        });

        expect(Array.from(new Uint8Array(options.challenge as ArrayBuffer))).toEqual([3, 4]);
        expect(Array.from(new Uint8Array(options.user.id as ArrayBuffer))).toEqual([1, 2]);
        expect(options.excludeCredentials?.[0]?.transports).toEqual(["internal"]);
        expect(options.extensions).toEqual({ credProps: true, prf: {} });
    });

    it("turn the PRF salt of request options into bytes", () => {
        const options = requestOptions({
            challenge: "AwQ",
            rpId: "ratchet.corp.example",
            allowCredentials: [{ type: "public-key", id: "BQY" }],
            extensions: { prf: { eval: { first: "BwgJ" } } },
        });
        const first = options.extensions?.prf?.eval?.first as Uint8Array;

        expect(Array.from(first)).toEqual([7, 8, 9]);
        expect(options.allowCredentials?.length).toBe(1);
    });
});

describe("the credential", () => {
    it("keeps the PRF output out of the credential", () => {
        const credential = {
            id: "AQID",
            rawId: new Uint8Array([1, 2, 3]).buffer,
            type: "public-key",
            authenticatorAttachment: "platform",
            response: {
                clientDataJSON: new Uint8Array([1]).buffer,
                authenticatorData: new Uint8Array([2]).buffer,
                signature: new Uint8Array([3]).buffer,
                userHandle: new Uint8Array([4]).buffer,
            },
            getClientExtensionResults: () => ({
                prf: { results: { first: new Uint8Array([9, 9]).buffer } },
            }),
        } as unknown as PublicKeyCredential;

        const answer = result(credential);

        expect(answer.prf).toBe("CQk");
        expect(answer.credential).toEqual({
            id: "AQID",
            rawId: "AQID",
            type: "public-key",
            authenticatorAttachment: "platform",
            response: {
                clientDataJSON: "AQ",
                authenticatorData: "Ag",
                signature: "Aw",
                userHandle: "BA",
            },
            clientExtensionResults: {},
        });
    });
});

describe("a refusal", () => {
    it("names the certificate only when Chromium says so", () => {
        const cert = new DOMException(
            "WebAuthn is not supported on sites with TLS certificate errors.",
            "NotAllowedError",
        );
        const canceled = new DOMException(
            "The operation either timed out or was not allowed.",
            "NotAllowedError",
        );

        expect(failureOf(cert)).toBe("failedCert");
        expect(failureOf(canceled)).toBe("failed");
        expect(failureOf(new DOMException("certificate", "SecurityError"))).toBe("failed");
    });
});
