import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useNavigate } from "react-router";
import { api, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import { Button, ButtonLink } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { Notice } from "../components/Notice/Notice";
import { RadioGroup } from "../components/RadioGroup/RadioGroup";
import { TextField } from "../components/TextField/TextField";
import { useToast } from "../components/Toast/Toast";
import { NotFound } from "../routes/NotFound";
import type { IssuerKeyStore } from "../api/values";
import { useBoot, useReboot } from "../session/useBoot";
import {
    CertificateFields,
    certificateRequest,
    missingFile,
    NO_FILES,
    type CertificateFiles,
} from "./CertificateFields";
import styles from "./clusters.module.css";
import { Failed } from "./Failed";
import {
    ConnectionFields,
    connectionRequest,
    missingConnection,
    NEW_CONNECTION,
    type Connection,
} from "./ConnectionFields";
import { CLUSTERS_KEY, useKeyStores } from "./queries";

/** How users get their certificates for the cluster: chosen once, never changed. */
type Mode = "uploaded" | "issued";

/** What an issued cluster needs besides its connection. */
interface IssuedFields {
    /** Its trust domain; empty takes it from the server identity. */
    trustDomain: string;
    keyStore: IssuerKeyStore;
}

/**
 * Adds a cluster that is already running: how to reach it, and how users get their certificates
 * for it. Uploaded: the adder's own certificate, which must hold admin on `*` there; adding
 * connects. Issued: the UI makes its intermediate CA's key and CSR, and the cluster stays pending
 * until the adder has the CSR signed and enrolls (`u5.md`). The same page for the first cluster
 * and every later one; the first makes its adder a UI admin and finishes setup, once active.
 */
export function AddCluster() {
    const boot = useBoot();

    if (boot.kind !== "signedIn" || !boot.session.canAddCluster) {
        return <NotFound />;
    }

    return <AddForm first={boot.firstCluster} />;
}

function AddForm({ first }: { first: boolean }) {
    const queryClient = useQueryClient();
    const navigate = useNavigate();
    const reboot = useReboot();
    const toast = useToast();
    const [connection, setConnection] = useState<Connection>(NEW_CONNECTION);
    const [mode, setMode] = useState<Mode>("uploaded");
    const [files, setFiles] = useState<CertificateFiles>(NO_FILES);
    const [issued, setIssued] = useState<IssuedFields>({ trustDomain: "", keyStore: "database" });
    const [wrong, setWrong] = useState<string | null>(null);
    const add = useMutation({
        mutationFn: async () => {
            const base = await connectionRequest(connection);
            const domain = issued.trustDomain.trim();
            const body =
                mode === "issued"
                    ? {
                          ...base,
                          mode,
                          trustDomain: domain === "" ? null : domain,
                          keyStore: issued.keyStore,
                      }
                    : { ...base, mode, certificate: await certificateRequest(files) };
            return read(api.POST("/api/clusters", { body }));
        },
        onSuccess: async (created) => {
            await queryClient.invalidateQueries({ queryKey: CLUSTERS_KEY });
            const name = created.cluster.name;
            const id = String(created.cluster.id);

            // Pending: nothing is proven yet. Next, the intermediate CA's chain.
            if (created.cluster.state === "pending") {
                toast.success(`${name} is pending: its key and CSR are made`);
                void navigate(`/clusters/${id}/issuer`);
                return;
            }

            // The adder is now proven admin on * there: a UI admin, and setup may be finished.
            await reboot();
            toast.success(
                first
                    ? `Connected to ${name}. You are now an admin of Ratchet UI.`
                    : `Connected to ${name}`,
            );
            void navigate(`/clusters/${id}`);
        },
    });
    const taken = add.error instanceof ApiProblem && add.error.is("exists");
    const change = () => {
        setWrong(null);
        add.reset();
    };
    return (
        <div className={styles.page}>
            <div className={styles.head}>
                <p className={styles.crumbs}>
                    <Link to="/clusters">Clusters</Link> / New cluster
                </p>
                <h1 className={styles.title}>Connect to a new cluster</h1>
                <p className={styles.muted}>
                    The UI connects to a cluster that is already running.
                </p>
            </div>
            <form
                className={styles.stack}
                noValidate
                onSubmit={(event) => {
                    event.preventDefault();
                    const found =
                        missingConnection(connection) ??
                        (mode === "issued"
                            ? missingDomain(connection, issued)
                            : missingFile(files));
                    setWrong(found);

                    if (found === null) {
                        add.mutate();
                    }
                }}
            >
                <Card title="Connection">
                    <ConnectionFields
                        value={connection}
                        onChange={(value) => {
                            setConnection(value);
                            change();
                        }}
                        nameError={
                            taken
                                ? `A cluster named ${connection.name.trim()} is already in this UI. Choose another name.`
                                : undefined
                        }
                        disabled={add.isPending}
                    />
                </Card>
                <Card
                    title="Your certificate"
                    description="How you, and everyone after you, get a certificate for this cluster. Chosen once: it cannot change later."
                >
                    <div className={styles.fields}>
                        <RadioGroup
                            label="Certificate"
                            options={MODES}
                            value={mode}
                            onValueChange={(value) => {
                                setMode(value === "issued" ? "issued" : "uploaded");
                                change();
                            }}
                            disabled={add.isPending}
                        />
                        {mode === "uploaded" ? (
                            <>
                                <p className={styles.muted}>
                                    From your company's CA. It must hold admin on * there: adding
                                    the cluster checks it.
                                </p>
                                <CertificateFields
                                    value={files}
                                    onChange={(value) => {
                                        setFiles(value);
                                        change();
                                    }}
                                    disabled={add.isPending}
                                />
                            </>
                        ) : (
                            <Issued
                                value={issued}
                                onChange={(value) => {
                                    setIssued(value);
                                    change();
                                }}
                                disabled={add.isPending}
                            />
                        )}
                    </div>
                </Card>
                {wrong !== null && (
                    <Notice tone="danger" live>
                        {wrong}
                    </Notice>
                )}
                {add.isError && !taken && <Failed error={add.error} />}
                <div className={styles.footer}>
                    <ButtonLink to="/clusters">Cancel</ButtonLink>
                    <Button type="submit" variant="primary" busy={add.isPending}>
                        {mode === "issued" ? "Create key and CSR" : "Connect"}
                    </Button>
                </div>
            </form>
        </div>
    );
}

const MODES = [
    { value: "uploaded", label: "Upload my own", detail: "From your company's CA. The default." },
    {
        value: "issued",
        label: "The UI issues it",
        detail: "Through an intermediate CA in this UI, signed by the cluster's client CA.",
    },
] as const;

/** An issued cluster needs its trust domain: given, or from the server identity. */
function missingDomain(connection: Connection, issued: IssuedFields): string | null {
    return issued.trustDomain.trim() === "" && connection.serverIdentity.trim() === ""
        ? "Give the trust domain, or a server identity it can come from."
        : null;
}

interface IssuedProps {
    value: IssuedFields;
    onChange: (value: IssuedFields) => void;
    disabled: boolean;
}

/** An issued cluster's trust domain, where its intermediate CA's key is kept, and what is next. */
function Issued({ value, onChange, disabled }: IssuedProps) {
    const stores = useKeyStores();
    const token = stores.data?.keyStores.includes("pkcs11") ?? false;
    return (
        <>
            <TextField
                label="Trust domain"
                help="The domain of this cluster's SPIFFE IDs, such as corp.example. The intermediate CA is limited to it."
                value={value.trustDomain}
                onChange={(event) => {
                    onChange({ ...value, trustDomain: event.target.value });
                }}
                disabled={disabled}
            />
            {token ? (
                <RadioGroup
                    label="Where the intermediate CA's key is kept"
                    options={KEY_STORES}
                    value={value.keyStore}
                    onValueChange={(store) => {
                        onChange({
                            ...value,
                            keyStore: store === "pkcs11" ? "pkcs11" : "database",
                        });
                    }}
                    disabled={disabled}
                />
            ) : (
                <p className={styles.muted}>
                    The intermediate CA's key is kept in this UI's database, encrypted with the
                    master key.
                </p>
            )}
            <Notice tone="info" title="Next: the intermediate CA">
                Create key and CSR makes the intermediate CA's key and its CSR. You have the CSR
                signed with the cluster's tool and upload the chain on Intermediate CA; then you
                enroll on Your certificate with your own certificate and key, which must hold admin
                on * there.
            </Notice>
        </>
    );
}

const KEY_STORES = [
    {
        value: "database",
        label: "This UI's database",
        detail: "Encrypted with the master key. The default.",
    },
    {
        value: "pkcs11",
        label: "PKCS#11 token",
        detail: "Set up by the operator. The key never leaves it.",
    },
] as const;
