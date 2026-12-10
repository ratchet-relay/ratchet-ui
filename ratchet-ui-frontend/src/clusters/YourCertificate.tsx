import { useMutation, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { Link } from "react-router";
import { day, moment } from "../account/dates";
import { api, done, read } from "../api/client";
import { clusterKey } from "../cluster/queries";
import { Button, ButtonLink } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { ConfirmDialog } from "../components/ConfirmDialog/ConfirmDialog";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { Notice } from "../components/Notice/Notice";
import { useToast } from "../components/Toast/Toast";
import { useReboot } from "../session/useBoot";
import {
    CertificateFields,
    certificateRequest,
    missingFile,
    NO_FILES,
    type CertificateFiles,
} from "./CertificateFields";
import styles from "./clusters.module.css";
import { DangerZone } from "./DangerZone";
import { fromBase64Url, KeyRefused, signerOf, toBase64Url } from "./enroll";
import { Failed } from "./Failed";
import { CLUSTERS_KEY, type Certificate, type ClusterDetail } from "./queries";
import { isIssued, trustDomainOf } from "./status";

interface YourCertificateProps {
    cluster: ClusterDetail;
    /** The user's certificate there, or null for none. */
    certificate: Certificate | null;
}

/**
 * The user's certificate for a cluster. With none, add one: upload it, or enroll on an issued
 * cluster. With one, what it is, Replace (upload or enroll again) and Remove; an expired one says
 * so first.
 */
export function YourCertificate({ cluster, certificate }: YourCertificateProps) {
    // The time the page opened: an expiry while it stays open shows at the next visit.
    const [openedAt] = useState(() => Date.now());

    if (certificate === null) {
        return isIssued(cluster.mode) ? (
            <Enroll cluster={cluster} replacing={false} />
        ) : (
            <Upload cluster={cluster} replacing={false} />
        );
    }

    const expired = Date.parse(certificate.notAfter) <= openedAt;
    return (
        <div className={styles.stack}>
            {expired && (
                <Notice tone="danger" title="Your certificate expired">
                    It expired on {day(certificate.notAfter)}.{" "}
                    {isIssued(cluster.mode)
                        ? `Enroll again to use ${cluster.name}.`
                        : `Replace it to use ${cluster.name} again.`}
                </Notice>
            )}
            <Card
                title="Your certificate"
                actions={
                    expired ? undefined : (
                        <ButtonLink to={`/c/${String(cluster.id)}`} variant="primary">
                            Open {cluster.name}
                        </ButtonLink>
                    )
                }
            >
                <KeyValue rows={rows(certificate)} />
            </Card>
            {isIssued(cluster.mode) ? (
                <Enroll cluster={cluster} replacing />
            ) : (
                <Upload cluster={cluster} replacing />
            )}
            <RemoveZone cluster={cluster} />
        </div>
    );
}

function rows(c: Certificate): [string, ReactNode][] {
    const chain = c.chainLength === 1 ? "1 certificate" : `${String(c.chainLength)} certificates`;
    return [
        ["Identity", <code key="id">{c.spiffeId}</code>],
        ["Issuer", c.issuer],
        ["Serial", <code key="serial">{c.serialNumber}</code>],
        ["SHA-256", <code key="sha">{c.fingerprintSha256}</code>],
        ["Key", c.keyAlgorithm],
        ["Valid", `${day(c.notBefore)} to ${day(c.notAfter)}`],
        ["Chain", chain],
        ["Admin on *", c.adminAll ? "Yes" : "No"],
        [c.enrolled ? "Enrolled" : "Uploaded", moment(c.uploadedAt)],
        ["Rights checked", c.rightsCheckedAt == null ? "Not yet" : moment(c.rightsCheckedAt)],
    ];
}

interface UploadProps {
    cluster: ClusterDetail;
    /** The user has a certificate there, which this replaces. */
    replacing: boolean;
}

/**
 * Uploads the user's certificate and key: the backend checks they match, then reads the user's
 * rights on the cluster with them.
 */
function Upload({ cluster, replacing }: UploadProps) {
    const queryClient = useQueryClient();
    const reboot = useReboot();
    const toast = useToast();
    const [files, setFiles] = useState<CertificateFiles>(NO_FILES);
    const [wrong, setWrong] = useState<string | null>(null);
    const upload = useMutation({
        mutationFn: async () => {
            const body = await certificateRequest(files);
            const path = { id: cluster.id };
            return read(api.PUT("/api/clusters/{id}/certificate", { params: { path }, body }));
        },
        onSuccess: async () => {
            // A proof of admin on * may make the user a UI admin.
            await reboot();
            await certificateChanged(queryClient, cluster.id);
            setFiles(NO_FILES);
            toast.success(replacing ? "Certificate replaced" : "Certificate added");
        },
    });
    const domain = trustDomainOf(cluster.serverIdentity);
    return (
        <Card
            title={replacing ? "Replace it" : `Add your certificate for ${cluster.name}`}
            description={
                replacing ? undefined : (
                    <>
                        Give your certificate from your company's CA for <code>{domain}</code>. What
                        you can do in {cluster.name} comes from its rights there.
                    </>
                )
            }
        >
            <CertificateFields
                value={files}
                onChange={(value) => {
                    setFiles(value);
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
                        const found = missingFile(files);
                        setWrong(found);

                        if (found === null) {
                            upload.mutate();
                        }
                    }}
                >
                    {replacing ? "Upload and check" : "Add certificate"}
                </Button>
                <span className={styles.muted}>
                    The UI checks the key matches and reads your rights on {cluster.name}.
                </span>
            </div>
        </Card>
    );
}

/**
 * Enrolls on an issued cluster (`u5.md` section 3.1): the user's own certificate goes to the
 * backend, and their key signs the backend's challenge here and is never sent. The UI then issues
 * them session certificates under its intermediate CA. On a pending cluster, the creator's
 * enrollment that proves admin on `*` makes it active.
 */
function Enroll({ cluster, replacing }: UploadProps) {
    const queryClient = useQueryClient();
    const reboot = useReboot();
    const toast = useToast();
    const [files, setFiles] = useState<CertificateFiles>(NO_FILES);
    const [wrong, setWrong] = useState<string | null>(null);
    const pending = cluster.state === "pending";
    const enroll = useMutation({
        mutationFn: async ({ certificate, key }: { certificate: File; key: File }) => {
            // The key opens before a challenge is asked for: one this browser cannot use stops here.
            const signer = await signerOf(await key.text());
            const path = { id: cluster.id };
            const challenge = await read(
                api.POST("/api/clusters/{id}/certificate/challenge", { params: { path } }),
            );

            if (!challenge.algorithms.includes(signer.algorithm)) {
                throw new KeyRefused(`${cluster.name} takes no ${signer.algorithm} signature.`);
            }

            const signature = await signer.sign(fromBase64Url(challenge.challenge));
            const body = {
                format: "enrollment",
                challengeId: challenge.challengeId,
                certificate: await certificate.text(),
                signature: toBase64Url(signature),
            };
            return read(api.PUT("/api/clusters/{id}/certificate", { params: { path }, body }));
        },
        onSuccess: async () => {
            // A proof of admin on * may make the user a UI admin, and activate a pending cluster.
            await reboot();
            await certificateChanged(queryClient, cluster.id);
            setFiles(NO_FILES);
            toast.success(
                pending
                    ? `${cluster.name} is active`
                    : replacing
                      ? "Enrolled again"
                      : `Enrolled on ${cluster.name}`,
            );
        },
    });
    const domain = trustDomainOf(cluster.serverIdentity);
    const ready = cluster.issuer?.ready ?? false;
    return (
        <Card
            title={replacing ? "Enroll again" : "Enroll"}
            description={
                replacing ? (
                    "With a new certificate, or the same one once it is renewed."
                ) : (
                    <>
                        Give your certificate from your company's CA for <code>{domain}</code>, and
                        its key. Your key signs in this browser and is never sent.
                        {pending &&
                            ` The UI then reaches ${cluster.name} for the first time and checks you are admin on * there.`}
                    </>
                )
            }
        >
            {!ready && (
                <Notice tone="warning" title="No intermediate CA in force">
                    Enrolling needs the intermediate CA's signed chain, uploaded on{" "}
                    <Link to={`/clusters/${String(cluster.id)}/issuer`}>Intermediate CA</Link>.
                </Notice>
            )}
            <CertificateFields
                value={files}
                onChange={(value) => {
                    setFiles(value);
                    setWrong(null);
                    enroll.reset();
                }}
                enrolling
                disabled={enroll.isPending}
            />
            {wrong !== null && (
                <Notice tone="danger" live>
                    {wrong}
                </Notice>
            )}
            {enroll.error instanceof KeyRefused ? (
                <Notice tone="danger" title="This key cannot sign here" live>
                    {enroll.error.message}
                </Notice>
            ) : (
                enroll.isError && <Failed error={enroll.error} />
            )}
            <div className={styles.actions}>
                <Button
                    variant="primary"
                    busy={enroll.isPending}
                    onClick={() => {
                        const found = missingFile(files);
                        setWrong(found);

                        if (found === null && files.certificate !== null && files.key !== null) {
                            enroll.mutate({ certificate: files.certificate, key: files.key });
                        }
                    }}
                >
                    {replacing ? "Enroll again" : "Enroll"}
                </Button>
                <span className={styles.muted}>
                    The UI checks your certificate and reads your rights on {cluster.name}.
                </span>
            </div>
        </Card>
    );
}

/** Removes the user's certificate for the cluster, after asking. */
function RemoveZone({ cluster }: { cluster: ClusterDetail }) {
    const queryClient = useQueryClient();
    const reboot = useReboot();
    const toast = useToast();
    const [asking, setAsking] = useState(false);
    const remove = useMutation({
        mutationFn: () =>
            done(
                api.DELETE("/api/clusters/{id}/certificate", {
                    params: { path: { id: cluster.id } },
                }),
            ),
        onSuccess: async () => {
            await reboot();
            await certificateChanged(queryClient, cluster.id);
            setAsking(false);
            toast.success("Certificate removed");
        },
    });
    return (
        <>
            <DangerZone
                title="Remove your certificate"
                text={`Deletes it from the UI. You can't use ${cluster.name} until you connect again.`}
                action={
                    <Button
                        variant="dangerOutline"
                        onClick={() => {
                            remove.reset();
                            setAsking(true);
                        }}
                    >
                        Remove certificate
                    </Button>
                }
            />
            <ConfirmDialog
                open={asking}
                onOpenChange={setAsking}
                title={`Remove your certificate for ${cluster.name}?`}
                description={`You can no longer use ${cluster.name} until you connect again.`}
                confirmLabel="Remove certificate"
                onConfirm={() => {
                    remove.mutate();
                }}
                busy={remove.isPending}
                error={remove.error}
            />
        </>
    );
}

/**
 * After the user's certificate for a cluster changed: the directory reads again, and what was read
 * from the cluster with the old certificate (its rights first) is dropped, so it reads again with
 * the new one.
 */
async function certificateChanged(queryClient: QueryClient, id: number) {
    queryClient.removeQueries({ queryKey: clusterKey(id) });
    await queryClient.invalidateQueries({ queryKey: CLUSTERS_KEY });
}
