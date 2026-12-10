import { Plus, X } from "lucide-react";
import type { components } from "../api/schema.gen";
import { Button, IconButton } from "../components/Button/Button";
import { FileDrop } from "../components/FileDrop/FileDrop";
import { TextField } from "../components/TextField/TextField";
import styles from "./clusters.module.css";
import { certificateProblem, MAX_UPLOAD_BYTES } from "./pem";
import type { AddressMapping, ClusterDetail } from "./queries";

/** A cluster's definition as the backend takes it. */
export type ClusterRequest = components["schemas"]["ClusterRequest"];

/** How the UI reaches a cluster, as the user edits it. */
export interface Connection {
    name: string;
    nodes: string[];
    /** The stored server CA (PEM) when changing a cluster; null when adding one. */
    serverCa: string | null;
    /** A new server CA file, which replaces the stored one. */
    serverCaFile: File | null;
    serverIdentity: string;
    addressMap: AddressMapping[];
}

/** A new cluster's connection: nothing filled in. */
export const NEW_CONNECTION: Connection = {
    name: "",
    nodes: [""],
    serverCa: null,
    serverCaFile: null,
    serverIdentity: "",
    addressMap: [],
};

/** A stored cluster's connection, to change it. */
export function connectionOf(cluster: ClusterDetail): Connection {
    return {
        name: cluster.name,
        nodes: cluster.nodes.length === 0 ? [""] : [...cluster.nodes],
        serverCa: cluster.serverCa,
        serverCaFile: null,
        serverIdentity: cluster.serverIdentity,
        addressMap: cluster.addressMap.map((m) => ({ ...m })),
    };
}

/** What is still missing before the connection can go, or null. */
export function missingConnection(connection: Connection): string | null {
    if (connection.name.trim() === "") {
        return "Give the cluster a name.";
    }

    if (connection.nodes.every((n) => n.trim() === "")) {
        return "Give at least one node address.";
    }

    return connection.serverCa === null && connection.serverCaFile === null
        ? "Give the server CA."
        : null;
}

/** The connection's part of the request body, with the server CA file read. */
export async function connectionRequest(connection: Connection): Promise<ClusterRequest> {
    const file = connection.serverCaFile;
    const identity = connection.serverIdentity.trim();
    return {
        name: connection.name.trim(),
        nodes: connection.nodes.map((n) => n.trim()).filter((n) => n !== ""),
        serverCa: file === null ? (connection.serverCa ?? "") : await file.text(),
        serverIdentity: identity === "" ? null : identity,
        addressMap: connection.addressMap
            .map((m) => ({ from: m.from.trim(), to: m.to.trim() }))
            .filter((m) => m.from !== "" || m.to !== ""),
    };
}

interface ConnectionFieldsProps {
    value: Connection;
    onChange: (value: Connection) => void;
    /** The backend refused the name (another cluster has it). */
    nameError?: string | undefined;
    disabled?: boolean;
}

/**
 * How the UI reaches a cluster: its name, the nodes to dial, the CA its nodes' certificates come
 * from, the identity they present, and the addresses to map for nodes behind NAT or a proxy.
 */
export function ConnectionFields({
    value,
    onChange,
    nameError,
    disabled = false,
}: ConnectionFieldsProps) {
    const set = (change: Partial<Connection>) => {
        onChange({ ...value, ...change });
    };
    const changing = value.serverCa !== null;
    return (
        <div className={styles.fields}>
            <TextField
                data-first-focus
                label="Name"
                help="How it shows in the UI."
                value={value.name}
                error={nameError}
                onChange={(event) => {
                    set({ name: event.target.value });
                }}
                disabled={disabled}
            />
            <Nodes
                nodes={value.nodes}
                onChange={(nodes) => {
                    set({ nodes });
                }}
                disabled={disabled}
            />
            <FileDrop
                label={changing ? "New server CA (PEM)" : "Server CA (PEM)"}
                help={
                    changing
                        ? "Leave empty to keep the current one."
                        : "The CA that signs the nodes' certificates."
                }
                accept=".pem,.crt,.cer"
                maxBytes={MAX_UPLOAD_BYTES}
                check={async (file) => certificateProblem(await file.text())}
                file={value.serverCaFile}
                onFileChange={(serverCaFile) => {
                    set({ serverCaFile });
                }}
                disabled={disabled}
            />
            <TextField
                label="Server identity (optional)"
                help="The SPIFFE ID the nodes present. Empty takes it from their certificate."
                value={value.serverIdentity}
                onChange={(event) => {
                    set({ serverIdentity: event.target.value });
                }}
                disabled={disabled}
            />
            <AddressMap
                rows={value.addressMap}
                onChange={(addressMap) => {
                    set({ addressMap });
                }}
                disabled={disabled}
            />
        </div>
    );
}

interface NodesProps {
    nodes: string[];
    onChange: (nodes: string[]) => void;
    disabled: boolean;
}

/** The nodes to dial, in order: one is enough, more are fallbacks. */
function Nodes({ nodes, onChange, disabled }: NodesProps) {
    return (
        <div className={styles.rows}>
            {nodes.map((node, index) => (
                <div key={index} className={styles.nodeRow}>
                    <TextField
                        label={index === 0 ? "Node address" : `Node address ${String(index + 1)}`}
                        help={
                            index === 0
                                ? "host:port. One is enough: the cluster gives the UI its other members."
                                : undefined
                        }
                        placeholder="ratchet-1.example.org:7480"
                        value={node}
                        onChange={(event) => {
                            onChange(nodes.map((n, i) => (i === index ? event.target.value : n)));
                        }}
                        disabled={disabled}
                    />
                    {index > 0 && (
                        <IconButton
                            label={`Remove node address ${String(index + 1)}`}
                            variant="ghost"
                            onClick={() => {
                                onChange(nodes.filter((_, i) => i !== index));
                            }}
                            disabled={disabled}
                        >
                            <X />
                        </IconButton>
                    )}
                </div>
            ))}
            <div>
                <Button
                    variant="ghost"
                    small
                    onClick={() => {
                        onChange([...nodes, ""]);
                    }}
                    disabled={disabled}
                >
                    <Plus aria-hidden="true" />
                    Add another node
                </Button>
            </div>
        </div>
    );
}

interface AddressMapProps {
    rows: AddressMapping[];
    onChange: (rows: AddressMapping[]) => void;
    disabled: boolean;
}

/** Advertised addresses mapped to the ones the UI dials. */
function AddressMap({ rows, onChange, disabled }: AddressMapProps) {
    const change = (index: number, row: AddressMapping) => {
        onChange(rows.map((r, i) => (i === index ? row : r)));
    };
    return (
        <fieldset className={styles.fieldset}>
            <legend className={styles.legend}>Address map (optional)</legend>
            <p className={styles.muted}>
                For nodes the UI reaches at another address, behind NAT or a proxy.
            </p>
            {rows.map((row, index) => (
                <div key={index} className={styles.mapRow}>
                    <TextField
                        label={`From ${String(index + 1)}`}
                        placeholder="10.1.4.11:7480"
                        value={row.from}
                        onChange={(event) => {
                            change(index, { ...row, from: event.target.value });
                        }}
                        disabled={disabled}
                    />
                    <TextField
                        label={`To ${String(index + 1)}`}
                        placeholder="ratchet-1.example.org:7480"
                        value={row.to}
                        onChange={(event) => {
                            change(index, { ...row, to: event.target.value });
                        }}
                        disabled={disabled}
                    />
                    <IconButton
                        label={`Remove mapping ${String(index + 1)}`}
                        variant="ghost"
                        onClick={() => {
                            onChange(rows.filter((_, i) => i !== index));
                        }}
                        disabled={disabled}
                    >
                        <X />
                    </IconButton>
                </div>
            ))}
            <div>
                <Button
                    variant="ghost"
                    small
                    onClick={() => {
                        onChange([...rows, { from: "", to: "" }]);
                    }}
                    disabled={disabled}
                >
                    <Plus aria-hidden="true" />
                    Add mapping
                </Button>
            </div>
        </fieldset>
    );
}
