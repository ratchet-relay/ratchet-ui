import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { useNavigate } from "react-router";
import { day } from "../account/dates";
import { api, done, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import { Button } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { ConfirmDialog } from "../components/ConfirmDialog/ConfirmDialog";
import { FormDialog } from "../components/FormDialog/FormDialog";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { Notice } from "../components/Notice/Notice";
import { TextField } from "../components/TextField/TextField";
import { useToast } from "../components/Toast/Toast";
import { useReboot } from "../session/useBoot";
import styles from "./clusters.module.css";
import {
    connectionOf,
    connectionRequest,
    ConnectionFields,
    missingConnection,
    type Connection,
} from "./ConnectionFields";
import { DangerZone } from "./DangerZone";
import { Failed } from "./Failed";
import { CLUSTERS_KEY, useClusters, type ClusterDetail } from "./queries";
import { isIssued, modeName, trustDomainOf } from "./status";

interface AboutProps {
    cluster: ClusterDetail;
    /** The user may change and remove it: proven admin on `*` there, or its pending creator. */
    manages: boolean;
}

/**
 * What the UI stores about a cluster: no certificate needed, open to everyone. Those who manage it
 * change and remove it here; the backend checks their right again at each call.
 */
export function About({ cluster, manages }: AboutProps) {
    const [doing, setDoing] = useState<"edit" | "remove" | null>(null);
    const addedBy = useAddedBy(cluster.id);
    const close = () => {
        setDoing(null);
    };
    return (
        <div className={styles.stack}>
            <Card
                title="Connection"
                description="What the UI stores. Nothing here needs a certificate."
                actions={
                    manages ? (
                        <Button
                            onClick={() => {
                                setDoing("edit");
                            }}
                        >
                            Edit
                        </Button>
                    ) : undefined
                }
            >
                <KeyValue rows={rows(cluster, addedBy)} />
            </Card>
            {manages && (
                <DangerZone
                    title="Remove this cluster"
                    text={
                        isIssued(cluster.mode)
                            ? `Removes ${cluster.name} from the UI for everyone, with its intermediate CA's key and every enrollment. The cluster itself keeps running.`
                            : `Removes ${cluster.name} from the UI for everyone, with every user's certificate for it. The cluster itself keeps running.`
                    }
                    action={
                        <Button
                            variant="dangerOutline"
                            onClick={() => {
                                setDoing("remove");
                            }}
                        >
                            Remove cluster
                        </Button>
                    }
                />
            )}
            {doing === "edit" && <EditCluster cluster={cluster} onClose={close} />}
            {doing === "remove" && <RemoveCluster cluster={cluster} onClose={close} />}
        </div>
    );
}

/** Who added the cluster, from the list (the cluster itself names only their id). */
function useAddedBy(id: number): string | null {
    const clusters = useClusters();
    return clusters.data?.find((c) => c.id === id)?.addedBy ?? null;
}

function rows(cluster: ClusterDetail, addedBy: string | null): [string, ReactNode][] {
    const caCount = (cluster.serverCa.match(/-----BEGIN CERTIFICATE-----/g) ?? []).length;
    return [
        ["Mode", modeName(cluster.mode)],
        ["Trust domain", <code key="domain">{trustDomainOf(cluster.serverIdentity)}</code>],
        ["Server identity", <code key="identity">{cluster.serverIdentity}</code>],
        [
            "Nodes",
            <span key="nodes" className={styles.lines}>
                {cluster.nodes.map((node) => (
                    <code key={node}>{node}</code>
                ))}
            </span>,
        ],
        [
            "Address map",
            cluster.addressMap.length === 0 ? (
                "None"
            ) : (
                <span key="map" className={styles.lines}>
                    {cluster.addressMap.map((m) => (
                        <span key={m.from}>
                            <code>{m.from}</code> reached as <code>{m.to}</code>
                        </span>
                    ))}
                </span>
            ),
        ],
        [
            "Server CA",
            caCount === 1 ? "1 certificate (PEM)" : `${String(caCount)} certificates (PEM)`,
        ],
        [
            "Added",
            addedBy === null ? day(cluster.createdAt) : `${day(cluster.createdAt)} by ${addedBy}`,
        ],
        ["Changed", day(cluster.updatedAt)],
    ];
}

interface DialogProps {
    cluster: ClusterDetail;
    onClose: () => void;
}

/**
 * Changes how the UI reaches the cluster; the backend connects with it before it saves. A pending
 * cluster is saved with no connection, and its trust domain may change until its chain is signed.
 */
function EditCluster({ cluster, onClose }: DialogProps) {
    const queryClient = useQueryClient();
    const toast = useToast();
    const [connection, setConnection] = useState<Connection>(() => connectionOf(cluster));
    const stored = trustDomainOf(cluster.serverIdentity);
    const [domain, setDomain] = useState(stored);
    const [wrong, setWrong] = useState<string | null>(null);
    const pending = cluster.state === "pending";
    const domainOpen = pending && !(cluster.issuer?.ready ?? false);
    const save = useMutation({
        mutationFn: async () => {
            const body = { ...(await connectionRequest(connection)), mode: cluster.mode };
            const trustDomain = domain.trim();

            // A new trust domain brings its server identity, unless the user gave another one.
            if (domainOpen && trustDomain !== stored) {
                body.trustDomain = trustDomain;

                if (body.serverIdentity === cluster.serverIdentity) {
                    body.serverIdentity = null;
                }
            }

            return read(
                api.PUT("/api/clusters/{id}", { params: { path: { id: cluster.id } }, body }),
            );
        },
        onSuccess: async (saved) => {
            await queryClient.invalidateQueries({ queryKey: CLUSTERS_KEY });
            toast.success(`${saved.name} saved`);
            onClose();
        },
    });
    const taken = save.error instanceof ApiProblem && save.error.is("exists");
    return (
        <FormDialog
            open
            onOpenChange={(open) => {
                if (!open) {
                    onClose();
                }
            }}
            title={`Edit ${cluster.name}`}
            description={
                pending
                    ? "Saved without a connection check. The key, the CSR and an uploaded chain are kept; the next enroll uses these details."
                    : "The UI connects with the new details before it saves them."
            }
            submitLabel="Save"
            busy={save.isPending}
            onSubmit={() => {
                const found = missingConnection(connection);
                setWrong(found);

                if (found === null) {
                    save.mutate();
                }
            }}
        >
            <ConnectionFields
                value={connection}
                onChange={(value) => {
                    setConnection(value);
                    save.reset();
                }}
                nameError={
                    taken ? "Another cluster in this UI has this name. Choose another." : undefined
                }
                disabled={save.isPending}
            />
            {domainOpen && (
                <TextField
                    label="Trust domain"
                    help="Changing it changes the signing command and the CSR file names."
                    value={domain}
                    onChange={(event) => {
                        setDomain(event.target.value);
                        save.reset();
                    }}
                    disabled={save.isPending}
                />
            )}
            {wrong !== null && (
                <Notice tone="danger" live>
                    {wrong}
                </Notice>
            )}
            {save.isError && !taken && <Failed error={save.error} />}
        </FormDialog>
    );
}

/** Removes the cluster for everyone, after its name is typed. */
function RemoveCluster({ cluster, onClose }: DialogProps) {
    const queryClient = useQueryClient();
    const navigate = useNavigate();
    const reboot = useReboot();
    const toast = useToast();
    const remove = useMutation({
        mutationFn: () =>
            done(api.DELETE("/api/clusters/{id}", { params: { path: { id: cluster.id } } })),
        onSuccess: async () => {
            // The user may have been a UI admin through this cluster alone.
            await reboot();
            queryClient.removeQueries({ queryKey: [...CLUSTERS_KEY, cluster.id] });
            await queryClient.invalidateQueries({ queryKey: CLUSTERS_KEY });
            toast.success(`${cluster.name} removed`);
            void navigate("/clusters");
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
            title={`Remove ${cluster.name}?`}
            description={`${cluster.name} leaves the UI for everyone who uses it, and their certificates for it are deleted. Nothing changes on the cluster.`}
            confirmLabel="Remove cluster"
            typed={cluster.name}
            onConfirm={() => {
                remove.mutate();
            }}
            busy={remove.isPending}
            error={remove.error}
        />
    );
}
