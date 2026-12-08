import { useQuery } from "@tanstack/react-query";
import { Navigate, useNavigate } from "react-router";
import { api, read } from "../../api/client";
import type { components } from "../../api/schema.gen";
import type { TlsWarning } from "../../api/values";
import { Badge } from "../../components/Badge/Badge";
import { Button } from "../../components/Button/Button";
import { KeyValue } from "../../components/KeyValue/KeyValue";
import { Notice } from "../../components/Notice/Notice";
import { Spinner } from "../../components/Spinner/Spinner";
import { needsToken, TOKEN_AGAIN } from "../setupSession";
import { WizardStep } from "../WizardStep";
import styles from "./steps.module.css";

type Environment = components["schemas"]["EnvironmentResponse"];
type Certificate = components["schemas"]["TlsCertificateResponse"];

/** What each certificate warning means here; none stops setup. */
const WARNINGS: Record<TlsWarning, readonly [string, string]> = {
    selfSigned: [
        "This certificate is self-signed",
        "Browsers will warn, and passkeys will not work.",
    ],
    privateIssuer: [
        "This certificate is issued by a private CA",
        "Passkeys work only on devices that trust it.",
    ],
    expiresSoon: ["This certificate expires within 30 days", "Replace it before it does."],
    notInCertificate: [
        "The public URL is not among this certificate's names",
        "Fine if a proxy in front presents another one.",
    ],
};

const DAY = new Intl.DateTimeFormat("en-US", { month: "short", day: "numeric", year: "numeric" });

/** Step 3: what the app was started with, from the config file and the environment. Read only. */
export function Environment() {
    const navigate = useNavigate();
    const environment = useQuery({
        queryKey: ["setup", "environment"],
        queryFn: () => read(api.GET("/api/setup/environment")),
    });

    if (needsToken(environment.error)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    return (
        <WizardStep
            title="Environment"
            intro="What this app was started with. Nothing to enter here."
            action={
                <Button
                    variant="primary"
                    disabled={!environment.isSuccess}
                    onClick={() => {
                        void navigate("/setup/master-key");
                    }}
                >
                    Continue
                </Button>
            }
        >
            <p className={styles.text}>
                These come from the config file and the environment. To change one, edit the file or
                the variable and restart the app.
            </p>
            {environment.isPending && (
                <p className={styles.inline}>
                    <Spinner />
                    Reading the environment
                </p>
            )}
            {environment.isError && (
                <Notice tone="danger" title="The environment cannot be read" live>
                    <p>{environment.error.message}</p>
                </Notice>
            )}
            {environment.isSuccess && <Facts environment={environment.data} />}
        </WizardStep>
    );
}

function Facts({ environment }: { environment: Environment }) {
    const database = environment.database ?? null;
    const certificate = environment.certificate ?? null;
    const masterKeyId = environment.masterKeyId ?? null;
    return (
        <>
            <KeyValue rows={[["Config file", <code>{environment.configFile}</code>]]} />
            <KeyValue
                rows={[
                    ["Public URL", <code>{environment.publicUrl}</code>],
                    ["Port", environment.port],
                    ["HTTPS", <Https environment={environment} />],
                ]}
            />
            {environment.https && certificate !== null && (
                <CertificateBox certificate={certificate} />
            )}
            <div className={styles.box}>
                <h2 className={styles.boxTitle}>Database</h2>
                {database === null ? (
                    <p className={styles.muted}>Not connected.</p>
                ) : (
                    <KeyValue
                        rows={[
                            ["Product", `${database.product} ${database.version}`],
                            ["Database", database.database],
                            ["User", database.user],
                        ]}
                    />
                )}
            </div>
            <KeyValue
                rows={[
                    [
                        "Master key",
                        masterKeyId === null ? (
                            <span className={styles.unusable}>
                                The master key given cannot be used (see the app&apos;s log)
                            </span>
                        ) : (
                            <span className={styles.inline}>
                                Key ID <code>{masterKeyId}</code>
                            </span>
                        ),
                    ],
                ]}
            />
        </>
    );
}

function Https({ environment }: { environment: Environment }) {
    if (environment.https) {
        return <Badge tone="success">On</Badge>;
    }

    const proxied = environment.publicUrl.startsWith("https://");
    return (
        <span className={styles.inline}>
            <Badge>Off</Badge>
            {proxied && <span className={styles.muted}>HTTPS is handled in front of this app</span>}
        </span>
    );
}

function CertificateBox({ certificate }: { certificate: Certificate }) {
    const warnings = certificate.warnings as TlsWarning[];
    const names = certificate.names.map((name, index) => (
        <span key={name}>
            {index > 0 && ", "}
            <code>{name}</code>
        </span>
    ));
    return (
        <div className={styles.box}>
            <div className={styles.boxHead}>
                <h2 className={styles.boxTitle}>Certificate</h2>
                {certificate.selfSigned && <Badge tone="warning">Self-signed</Badge>}
            </div>
            <KeyValue
                rows={[
                    ["Subject", <code>{certificate.subject}</code>],
                    ["Names", <span>{names}</span>],
                    ["Issuer", <code>{certificate.issuer}</code>],
                    [
                        "Valid",
                        `${DAY.format(new Date(certificate.notBefore))} to ${DAY.format(new Date(certificate.notAfter))}`,
                    ],
                ]}
            />
            {warnings.map((warning) => (
                <Notice key={warning} tone="warning" title={WARNINGS[warning][0]}>
                    <p>{WARNINGS[warning][1]}</p>
                </Notice>
            ))}
        </div>
    );
}
