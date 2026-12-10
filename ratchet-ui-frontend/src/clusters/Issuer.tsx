import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { useNavigate } from "react-router";
import { day, moment } from "../account/dates";
import { api, done, read } from "../api/client";
import type { IssuerKeyStore } from "../api/values";
import { Button } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { CodeBlock } from "../components/CodeBlock/CodeBlock";
import { ConfirmDialog } from "../components/ConfirmDialog/ConfirmDialog";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { FileDrop } from "../components/FileDrop/FileDrop";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { SectionLoader } from "../components/Loader/Loader";
import { Notice } from "../components/Notice/Notice";
import { RadioGroup } from "../components/RadioGroup/RadioGroup";
import { useToast } from "../components/Toast/Toast";
import styles from "./clusters.module.css";
import { Failed } from "./Failed";
import { certificateProblem, MAX_UPLOAD_BYTES } from "./pem";
import {
    CLUSTERS_KEY,
    useIssuer,
    useKeyStores,
    type ClusterDetail,
    type Issuer as IssuerData,
} from "./queries";

type Active = NonNullable<IssuerData["active"]>;
type Waiting = NonNullable<IssuerData["waiting"]>;

interface IssuerProps {
    cluster: ClusterDetail;
    /** The user may change it: proven admin on `*` there, or the pending cluster's creator. */
    manages: boolean;
}

/**
 * The intermediate CA of an issued cluster (`u5.md` section 2): the active one, which signs the
 * session certificates of everyone enrolled; a key waiting for the operator's signed chain, with
 * its CSR and the command to run; and a new key, to rekey. Those who manage the cluster act here.
 */
export function Issuer({ cluster, manages }: IssuerProps) {
    const issuer = useIssuer(cluster.id);
    // The time the page opened: an end while it stays open shows at the next visit.
    const [openedAt] = useState(() => Date.now());

    if (issuer.isError) {
        return (
            <ErrorState
                error={issuer.error}
                onRetry={() => void issuer.refetch()}
                retrying={issuer.isFetching}
            />
        );
    }

    if (issuer.isPending) {
        return <SectionLoader />;
    }

    const { active, waiting } = issuer.data;
    return (
        <div className={styles.stack}>
            {active == null ? (
                <Notice tone="info" title="No signed chain yet">
                    Until the CSR below is signed and its chain uploaded, no one can enroll on{" "}
                    {cluster.name}.
                </Notice>
            ) : (
                <ActiveCard issuer={active} openedAt={openedAt} />
            )}
            {waiting != null && manages && (
                <WaitingCard cluster={cluster} waiting={waiting} replacing={active != null} />
            )}
            {waiting == null && manages && <Rekey cluster={cluster} />}
        </div>
    );
}

/** Where a key is kept, for people. */
function keyStoreName(store: string, ref: string | null | undefined): string {
    if ((store as IssuerKeyStore) === "pkcs11") {
        return ref == null ? "PKCS#11 token" : `PKCS#11 token (${ref})`;
    }

    return "This UI's database";
}

/**
 * The active intermediate CA. What the backend warns of is told from its fields: ended, or signed
 * without a name constraint. That it ends soon is the app's banner (`issuerExpiring`).
 */
function ActiveCard({ issuer, openedAt }: { issuer: Active; openedAt: number }) {
    const ended = Date.parse(issuer.notAfter) <= openedAt;
    const rows: [string, ReactNode][] = [
        ["Subject", issuer.subject],
        [
            "Limited to",
            issuer.nameConstraint == null ? (
                "Any trust domain"
            ) : (
                <code key="constraint">{issuer.nameConstraint}</code>
            ),
        ],
        ["Valid", `${day(issuer.notBefore)} to ${day(issuer.notAfter)}`],
        ["SHA-256", <code key="sha">{issuer.fingerprintSha256}</code>],
        ["Signed by", issuer.anchor.subject],
        ["Its SHA-256", <code key="anchor">{issuer.anchor.fingerprintSha256}</code>],
        ["Key kept in", keyStoreName(issuer.keyStore, issuer.keyRef)],
    ];
    return (
        <>
            {ended && (
                <Notice tone="danger" title="The intermediate CA ended">
                    It ended on {day(issuer.notAfter)}. No one can enroll or connect until a new
                    key's signed chain is uploaded.
                </Notice>
            )}
            {issuer.nameConstraint == null && (
                <Notice tone="warning" title="Signed without --domain">
                    This intermediate CA can mint IDs in any trust domain. Make a new key and have
                    its CSR signed with the command shown, which limits it.
                </Notice>
            )}
            <Card
                title="Intermediate CA"
                description="Signs the session certificates of everyone enrolled here."
            >
                <KeyValue rows={rows} />
            </Card>
        </>
    );
}

interface WaitingProps {
    cluster: ClusterDetail;
    waiting: Waiting;
    /** An active intermediate CA stays in force until this key's chain is uploaded. */
    replacing: boolean;
}

/** A key waiting for its signed chain: the CSR to download, the command, and the upload. */
function WaitingCard({ cluster, waiting, replacing }: WaitingProps) {
    const [dropping, setDropping] = useState(false);
    const rows: [string, ReactNode][] = [
        ["CSR file", <code key="file">{waiting.csrFile}</code>],
        ["Key SHA-256", <code key="sha">{waiting.publicKeySha256}</code>],
        ["Key kept in", keyStoreName(waiting.keyStore, waiting.keyRef)],
        ["Made", moment(waiting.createdAt)],
    ];
    return (
        <>
            <Card
                title={replacing ? "New key, waiting for its chain" : "Certificate signing request"}
                description={
                    replacing
                        ? "The active intermediate CA stays in force until this key's chain is uploaded."
                        : undefined
                }
                actions={
                    <>
                        <Button
                            onClick={() => {
                                setDropping(true);
                            }}
                        >
                            {replacing ? "Drop this key" : "Make a new key"}
                        </Button>
                        <Button
                            variant="primary"
                            onClick={() => {
                                download(waiting.csrFile, waiting.csr);
                            }}
                        >
                            Download CSR
                        </Button>
                    </>
                }
            >
                <div className={styles.fields}>
                    <KeyValue rows={rows} />
                    <div className={styles.fields}>
                        <p className={styles.muted}>
                            Run this on a node of {cluster.name}, with the CSR beside it. It writes{" "}
                            <code>{waiting.chainFile}</code>.
                        </p>
                        <CodeBlock copy={{ text: waiting.command, what: "signing command" }}>
                            {waiting.command}
                        </CodeBlock>
                        <Notice tone="warning">{waiting.notice}</Notice>
                    </div>
                    <ChainUpload cluster={cluster} chainFile={waiting.chainFile} />
                </div>
            </Card>
            {dropping && (
                <DropWaiting
                    cluster={cluster}
                    replacing={replacing}
                    onClose={() => {
                        setDropping(false);
                    }}
                />
            )}
        </>
    );
}

/** Saves a text as a file, as the browser downloads one. */
function download(name: string, text: string) {
    const url = URL.createObjectURL(new Blob([text], { type: "application/pkcs10" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = name;
    link.click();
    URL.revokeObjectURL(url);
}

/** Uploads the chain the operator's command wrote; on a pending cluster, enrolling comes next. */
function ChainUpload({ cluster, chainFile }: { cluster: ClusterDetail; chainFile: string }) {
    const queryClient = useQueryClient();
    const navigate = useNavigate();
    const toast = useToast();
    const [file, setFile] = useState<File | null>(null);
    const [wrong, setWrong] = useState<string | null>(null);
    const upload = useMutation({
        mutationFn: async (chain: File) => {
            const body = { chain: await chain.text() };
            const path = { id: cluster.id };
            return read(api.PUT("/api/clusters/{id}/issuer", { params: { path }, body }));
        },
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: CLUSTERS_KEY });
            setFile(null);
            toast.success("Chain uploaded");

            if (cluster.state === "pending") {
                void navigate(`/clusters/${String(cluster.id)}/certificate`);
            }
        },
    });
    return (
        <div className={styles.fields}>
            <FileDrop
                label="Signed chain (PEM)"
                help={`The file the command wrote, ${chainFile}: the intermediate CA, then the client CA. At most 64 KiB.`}
                accept=".pem,.crt"
                maxBytes={MAX_UPLOAD_BYTES}
                check={async (chain) => certificateProblem(await chain.text())}
                file={file}
                onFileChange={(chain) => {
                    setFile(chain);
                    setWrong(null);
                    upload.reset();
                }}
                disabled={upload.isPending}
            />
            {wrong !== null && (
                <Notice tone="danger" live>
                    {wrong}
                </Notice>
            )}
            {upload.isError && <Failed error={upload.error} />}
            <div className={styles.actions}>
                <Button
                    variant="primary"
                    busy={upload.isPending}
                    onClick={() => {
                        if (file === null) {
                            setWrong("Give the signed chain.");
                        } else {
                            upload.mutate(file);
                        }
                    }}
                >
                    Upload chain
                </Button>
            </div>
        </div>
    );
}

interface DropProps {
    cluster: ClusterDetail;
    replacing: boolean;
    onClose: () => void;
}

/**
 * Drops the waiting key. Beside an active intermediate CA, that is all; with none, a new key and
 * CSR are made in its place, as a cluster without a key could never be finished.
 */
function DropWaiting({ cluster, replacing, onClose }: DropProps) {
    const queryClient = useQueryClient();
    const toast = useToast();
    const drop = useMutation({
        mutationFn: async () => {
            const path = { id: cluster.id };
            await done(api.DELETE("/api/clusters/{id}/issuer/waiting", { params: { path } }));

            if (!replacing) {
                await read(api.POST("/api/clusters/{id}/issuer/rekey", { params: { path } }));
            }
        },
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: CLUSTERS_KEY });
            toast.success(replacing ? "Key dropped" : "New key and CSR made");
            onClose();
        },
    });
    return (
        <ConfirmDialog
            open
            onOpenChange={(open) => {
                if (!open) {
                    onClose();
                }
            }}
            title={replacing ? "Drop the waiting key?" : "Make a new key and CSR?"}
            description={
                replacing
                    ? "A chain signed for its CSR can no longer be uploaded. The active intermediate CA stays."
                    : "The current key and CSR are dropped: a chain signed for them can no longer be uploaded."
            }
            confirmLabel={replacing ? "Drop key" : "Make a new key"}
            onConfirm={() => {
                drop.mutate();
            }}
            busy={drop.isPending}
            error={drop.error}
        />
    );
}

/** Makes a new key and CSR next to the active intermediate CA, to rekey before it ends. */
function Rekey({ cluster }: { cluster: ClusterDetail }) {
    const queryClient = useQueryClient();
    const toast = useToast();
    const stores = useKeyStores();
    const token = stores.data?.keyStores.includes("pkcs11") ?? false;
    const [store, setStore] = useState<IssuerKeyStore | null>(null);
    const rekey = useMutation({
        mutationFn: () => {
            const path = { id: cluster.id };
            const body = { keyStore: store };
            return read(api.POST("/api/clusters/{id}/issuer/rekey", { params: { path }, body }));
        },
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: CLUSTERS_KEY });
            toast.success("New key and CSR made");
        },
    });
    return (
        <Card
            title="New key"
            description="Makes a new key and CSR next to the active intermediate CA. Everyone keeps working on the active one until the new chain is uploaded."
        >
            <div className={styles.fields}>
                {token && (
                    <RadioGroup
                        label="Where the new key is kept"
                        options={[
                            { value: "same", label: "Where the active key is" },
                            { value: "database", label: "This UI's database" },
                            { value: "pkcs11", label: "PKCS#11 token" },
                        ]}
                        value={store ?? "same"}
                        onValueChange={(value) => {
                            setStore(value === "database" || value === "pkcs11" ? value : null);
                        }}
                        disabled={rekey.isPending}
                    />
                )}
                {rekey.isError && <Failed error={rekey.error} />}
                <div className={styles.actions}>
                    <Button
                        busy={rekey.isPending}
                        onClick={() => {
                            rekey.mutate();
                        }}
                    >
                        Make a new key
                    </Button>
                </div>
            </div>
        </Card>
    );
}
