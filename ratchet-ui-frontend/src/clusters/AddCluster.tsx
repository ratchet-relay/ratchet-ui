import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useNavigate } from "react-router";
import { api, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import { Button, ButtonLink } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { Notice } from "../components/Notice/Notice";
import { useToast } from "../components/Toast/Toast";
import { NotFound } from "../routes/NotFound";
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
import { CLUSTERS_KEY } from "./queries";

/**
 * Adds a cluster that is already running: how to reach it, and the adder's certificate for it,
 * which must hold admin on `*` there. The same page for the first cluster and every later one;
 * the first makes its adder a UI admin and finishes setup. (Issued mode joins in F4b.)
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
    const [files, setFiles] = useState<CertificateFiles>(NO_FILES);
    const [wrong, setWrong] = useState<string | null>(null);
    const add = useMutation({
        mutationFn: async () => {
            const body = {
                ...(await connectionRequest(connection)),
                mode: "uploaded",
                certificate: await certificateRequest(files),
            };
            return read(api.POST("/api/clusters", { body }));
        },
        onSuccess: async (created) => {
            // The adder is now proven admin on * there: a UI admin, and setup may be finished.
            await reboot();
            await queryClient.invalidateQueries({ queryKey: CLUSTERS_KEY });
            const name = created.cluster.name;
            toast.success(
                first
                    ? `${name} is added. You are now an admin of Ratchet UI.`
                    : `${name} is added`,
            );
            void navigate(`/clusters/${String(created.cluster.id)}`);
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
                    <Link to="/clusters">Clusters</Link> / Add
                </p>
                <h1 className={styles.title}>Add cluster</h1>
                <p className={styles.muted}>
                    The UI connects to a cluster that is already running.
                </p>
            </div>
            <form
                className={styles.stack}
                noValidate
                onSubmit={(event) => {
                    event.preventDefault();
                    const found = missingConnection(connection) ?? missingFile(files);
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
                    description="From your company's CA. It must hold admin on * there: adding the cluster checks it."
                >
                    <CertificateFields
                        value={files}
                        onChange={(value) => {
                            setFiles(value);
                            change();
                        }}
                        disabled={add.isPending}
                    />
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
                        Add cluster
                    </Button>
                </div>
            </form>
        </div>
    );
}
