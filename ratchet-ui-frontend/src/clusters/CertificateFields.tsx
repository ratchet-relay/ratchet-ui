import type { components } from "../api/schema.gen";
import { FileDrop } from "../components/FileDrop/FileDrop";
import { RadioGroup } from "../components/RadioGroup/RadioGroup";
import { TextField } from "../components/TextField/TextField";
import styles from "./clusters.module.css";
import { base64Of, certificateProblem, keyProblem, MAX_UPLOAD_BYTES } from "./pem";

/** A certificate and key as the backend takes them. */
export type CertificateRequest = components["schemas"]["CertificateRequest"];

/** The files of an upload, as the user gives them. */
export interface CertificateFiles {
    format: "pem" | "pkcs12";
    certificate: File | null;
    key: File | null;
    bundle: File | null;
    password: string;
}

/** Nothing given yet: PEM and key, the common case. */
export const NO_FILES: CertificateFiles = {
    format: "pem",
    certificate: null,
    key: null,
    bundle: null,
    password: "",
};

/** What is still missing before the upload can go, or null. */
export function missingFile(files: CertificateFiles): string | null {
    if (files.format === "pkcs12") {
        return files.bundle === null ? "Give the PKCS#12 bundle." : null;
    }

    if (files.certificate === null) {
        return "Give the certificate.";
    }

    return files.key === null ? "Give the private key." : null;
}

/** The upload's body, read from the files (which must all be given). */
export async function certificateRequest(files: CertificateFiles): Promise<CertificateRequest> {
    if (files.format === "pkcs12" && files.bundle !== null) {
        return { format: "pkcs12", pkcs12: await base64Of(files.bundle), password: files.password };
    }

    if (files.certificate === null || files.key === null) {
        throw new Error("certificateRequest before every file is given");
    }

    return {
        format: "pem",
        certificate: await files.certificate.text(),
        privateKey: await files.key.text(),
    };
}

interface CertificateFieldsProps {
    value: CertificateFiles;
    onChange: (value: CertificateFiles) => void;
    /** To enroll: PEM only (WebCrypto opens no PKCS#12), and the key stays in the browser. */
    enrolling?: boolean;
    disabled?: boolean;
}

/**
 * The user's certificate and key for a cluster: a PEM certificate and its key, or one PKCS#12
 * bundle with its password. The files are checked here before anything is sent.
 */
export function CertificateFields({
    value,
    onChange,
    enrolling = false,
    disabled = false,
}: CertificateFieldsProps) {
    const set = (change: Partial<CertificateFiles>) => {
        onChange({ ...value, ...change });
    };
    return (
        <div className={styles.fields}>
            {!enrolling && (
                <RadioGroup
                    label="Format"
                    options={[
                        { value: "pem", label: "PEM certificate and key" },
                        { value: "pkcs12", label: "PKCS#12 bundle" },
                    ]}
                    value={value.format}
                    onValueChange={(format) => {
                        set({ format: format === "pkcs12" ? "pkcs12" : "pem" });
                    }}
                    disabled={disabled}
                />
            )}
            {enrolling || value.format === "pem" ? (
                <div className={styles.pair}>
                    <FileDrop
                        label="Certificate (PEM)"
                        help="Your certificate, then any intermediates."
                        accept=".pem,.crt,.cer"
                        maxBytes={MAX_UPLOAD_BYTES}
                        check={async (file) => certificateProblem(await file.text())}
                        file={value.certificate}
                        onFileChange={(certificate) => {
                            set({ certificate });
                        }}
                        disabled={disabled}
                    />
                    <FileDrop
                        label="Private key (PKCS#8 PEM)"
                        help={enrolling ? "Stays in this browser." : undefined}
                        accept=".key,.pem"
                        maxBytes={MAX_UPLOAD_BYTES}
                        check={async (file) => keyProblem(await file.text())}
                        file={value.key}
                        onFileChange={(key) => {
                            set({ key });
                        }}
                        disabled={disabled}
                    />
                </div>
            ) : (
                <div className={styles.pair}>
                    <FileDrop
                        label="Bundle (PKCS#12)"
                        accept=".p12,.pfx"
                        maxBytes={MAX_UPLOAD_BYTES}
                        file={value.bundle}
                        onFileChange={(bundle) => {
                            set({ bundle });
                        }}
                        disabled={disabled}
                    />
                    <TextField
                        label="Bundle password"
                        type="password"
                        autoComplete="off"
                        value={value.password}
                        onChange={(event) => {
                            set({ password: event.target.value });
                        }}
                        disabled={disabled}
                    />
                </div>
            )}
        </div>
    );
}
