import { ChevronDown, Plus } from "lucide-react";
import { useState } from "react";
import { ApiProblem } from "../api/problem";
import { Badge } from "../components/Badge/Badge";
import { Button } from "../components/Button/Button";
import { ConfirmDialog } from "../components/ConfirmDialog/ConfirmDialog";
import { KeyValue } from "../components/KeyValue/KeyValue";
import {
    Menu,
    MenuItem,
    MenuLabel,
    MenuLink,
    MenuSeparator,
    RowMenu,
} from "../components/Menu/Menu";
import { Table, type Column, type More } from "../components/Table/Table";
import { Tabs } from "../components/Tabs/Tabs";
import { useToast } from "../components/Toast/Toast";
import {
    UnlockDialog,
    type PasskeyProblem,
    type UnlockFailure,
    type UnlockMethod,
} from "../components/UnlockDialog/UnlockDialog";
import styles from "./KitPage.module.css";
import { Specimen } from "./Specimen";

/** How long a pretend call runs in the sandbox. */
const CALL_MS = 1500;

/** A pretend call: runs `then` after {@link CALL_MS}. */
function later(then: () => void) {
    setTimeout(then, CALL_MS);
}

/** The F1c-2b parts: tables, menus, tabs, the confirm and unlock dialogs. */
export function StructureSpecimens() {
    return (
        <>
            <WholeListSpecimen />
            <PagedSpecimens />
            <MenuSpecimen />
            <TabsSpecimen />
            <ConfirmSpecimens />
            <UnlockSpecimens />
        </>
    );
}

interface ClusterRow {
    id: string;
    name: string;
    state: "Active" | "Pending";
    nodes: number;
}

const CLUSTERS: readonly ClusterRow[] = [
    { id: "1", name: "prod-eu", state: "Active", nodes: 5 },
    { id: "2", name: "node-10", state: "Active", nodes: 3 },
    { id: "3", name: "staging", state: "Pending", nodes: 3 },
    { id: "4", name: "node-2", state: "Active", nodes: 12 },
];

const CLUSTER_COLUMNS: readonly Column<ClusterRow>[] = [
    { key: "name", header: "Name", cell: (row) => row.name, sortValue: (row) => row.name },
    {
        key: "state",
        header: "State",
        cell: (row) => (
            <Badge tone={row.state === "Active" ? "success" : "warning"}>{row.state}</Badge>
        ),
        sortValue: (row) => row.state,
    },
    {
        key: "nodes",
        header: "Nodes",
        cell: (row) => row.nodes,
        sortValue: (row) => row.nodes,
        numeric: true,
    },
];

function WholeListSpecimen() {
    const [removing, setRemoving] = useState<ClusterRow | null>(null);
    return (
        <Specimen title="Table, whole list (sorts in the browser)">
            <Table
                title="Your clusters"
                description="Sorted by name first; a heading sorts, again flips it."
                actions={
                    <Button small>
                        <Plus aria-hidden="true" />
                        Connect to a new cluster
                    </Button>
                }
                columns={CLUSTER_COLUMNS}
                rows={CLUSTERS}
                rowKey={(row) => row.id}
                sort={{ column: "name", direction: "ascending" }}
                rowMenu={(row) => (
                    <RowMenu name={row.name}>
                        <MenuLink to="/dev/kit">Open</MenuLink>
                        <MenuItem onSelect={() => undefined}>Details</MenuItem>
                        <MenuSeparator />
                        <MenuItem
                            danger
                            onSelect={() => {
                                setRemoving(row);
                            }}
                        >
                            Remove cluster
                        </MenuItem>
                    </RowMenu>
                )}
            />
            <ConfirmDialog
                open={removing !== null}
                onOpenChange={() => {
                    setRemoving(null);
                }}
                title={`Remove ${removing?.name ?? ""}?`}
                description="Ratchet UI forgets the cluster and every certificate for it. The cluster itself is not touched."
                confirmLabel="Remove cluster"
                onConfirm={() => {
                    setRemoving(null);
                }}
            />
        </Specimen>
    );
}

interface AuditRow {
    id: number;
    action: string;
}

/** A page of pretend audit rows, newest first. */
function page(from: number, size: number): AuditRow[] {
    return Array.from({ length: size }, (_, index) => ({
        id: from - index,
        action: index % 2 === 0 ? "topic.create" : "acl.change",
    }));
}

const AUDIT_COLUMNS: readonly Column<AuditRow>[] = [
    { key: "id", header: "Id", cell: (row) => row.id, numeric: true },
    { key: "action", header: "Action", cell: (row) => <code>{row.action}</code> },
];

const PAGE_SIZE = 3;
const PAGES = 3;

function PagedSpecimens() {
    const [rows, setRows] = useState<AuditRow[]>(() => page(100, PAGE_SIZE));
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState<unknown>(null);
    const [failNext, setFailNext] = useState(false);
    const more: More = {
        hasMore: rows.length < PAGE_SIZE * PAGES,
        loading,
        error,
        onLoadMore: () => {
            setLoading(true);
            later(() => {
                setLoading(false);

                if (failNext) {
                    setFailNext(false);
                    setError(ApiProblem.noAnswer(null));
                    return;
                }

                setError(null);
                setRows((shown) => [...shown, ...page(100 - shown.length, PAGE_SIZE)]);
            });
        },
    };
    const failed: More = {
        hasMore: true,
        loading: false,
        error: refused(),
        onLoadMore: () => undefined,
    };
    return (
        <Specimen title="Table, paged (server's order, Load more)">
            <Table
                title="Audit log"
                columns={AUDIT_COLUMNS}
                rows={rows}
                rowKey={(row) => String(row.id)}
                more={more}
            />
            <div className={styles.row}>
                <Button
                    small
                    onClick={() => {
                        setFailNext(true);
                    }}
                >
                    {failNext ? "The next load fails" : "Fail the next load"}
                </Button>
                <Button
                    small
                    onClick={() => {
                        setRows(page(100, PAGE_SIZE));
                        setError(null);
                    }}
                >
                    Start over
                </Button>
            </div>
            <Table
                title="Load more failed"
                columns={AUDIT_COLUMNS}
                rows={page(100, 2)}
                rowKey={(row) => String(row.id)}
                more={failed}
            />
        </Specimen>
    );
}

function MenuSpecimen() {
    const trigger = (
        <Button small>
            Actions
            <ChevronDown aria-hidden="true" />
        </Button>
    );
    return (
        <Specimen title="Menu">
            <div className={styles.row}>
                <Menu trigger={trigger} align="start">
                    <MenuLabel>orders.eu.created</MenuLabel>
                    <MenuItem onSelect={() => undefined} note="Change retention or limits">
                        Alter
                    </MenuItem>
                    <MenuItem onSelect={() => undefined}>Publish a message</MenuItem>
                    <MenuItem onSelect={() => undefined} disabled note="Needs admin on the topic">
                        Extensions
                    </MenuItem>
                    <MenuSeparator />
                    <MenuItem danger onSelect={() => undefined}>
                        Drop topic
                    </MenuItem>
                </Menu>
            </div>
        </Specimen>
    );
}

function TabsSpecimen() {
    return (
        <Specimen title="Tabs">
            <Tabs
                label="Account"
                tabs={[
                    { value: "profile", label: "Profile", content: <p>Name and e-mail.</p> },
                    { value: "password", label: "Password", content: <p>Change it here.</p> },
                    { value: "unlock", label: "Unlock methods", content: <p>Passkeys.</p> },
                    { value: "activity", label: "My activity", content: <p>Your writes.</p> },
                ]}
            />
        </Specimen>
    );
}

function refused() {
    return new ApiProblem({
        status: 409,
        title: "The topic changed",
        detail: "Someone changed orders.eu.created since you opened it. Close and look again.",
        reason: "staleVersion",
    });
}

const RETENTION_IMPACT = (
    <KeyValue
        rows={[
            ["Retention", "7 days → 3 days"],
            ["Messages removed", "4,210,332"],
            ["Size removed", "3.1 GB in 18 files"],
        ]}
    />
);

const DROP_IMPACT = (
    <KeyValue
        rows={[
            ["Messages", "18,402,331 (14.2 GB)"],
            ["Partitions", "12"],
            [
                "Active consumers",
                <Badge key="c" tone="warning">
                    3 now
                </Badge>,
            ],
            ["ACL rules naming it", "4 (kept)"],
        ]}
    />
);

function ConfirmSpecimens() {
    const toast = useToast();
    const [open, setOpen] = useState<"retention" | "drop" | null>(null);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState<unknown>(null);
    const show = (which: "retention" | "drop") => {
        setError(null);
        setOpen(which);
    };
    const close = () => {
        setOpen(null);
    };
    return (
        <Specimen title="Confirm dialogs">
            <div className={styles.row}>
                <Button
                    small
                    onClick={() => {
                        show("retention");
                    }}
                >
                    Lower retention (succeeds)
                </Button>
                <Button
                    small
                    onClick={() => {
                        show("drop");
                    }}
                >
                    Drop topic (typed, refused)
                </Button>
            </div>
            <ConfirmDialog
                open={open === "retention"}
                onOpenChange={close}
                title="Remove data from orders.eu.created?"
                description="This change lowers a limit. The server removes what falls outside it at once; it cannot be undone."
                confirmLabel="Apply and remove data"
                busy={busy}
                onConfirm={() => {
                    setBusy(true);
                    later(() => {
                        setBusy(false);
                        close();
                        toast.success("Retention lowered", "orders.eu.created keeps 3 days.");
                    });
                }}
            >
                {RETENTION_IMPACT}
            </ConfirmDialog>
            <ConfirmDialog
                open={open === "drop"}
                onOpenChange={close}
                title="Drop orders.eu.created?"
                description="The topic and everything below goes. Readers and writers lose it at once."
                confirmLabel="Drop topic"
                typed="orders.eu.created"
                busy={busy}
                error={error}
                onConfirm={() => {
                    setBusy(true);
                    later(() => {
                        setBusy(false);
                        setError(refused());
                    });
                }}
            >
                {DROP_IMPACT}
            </ConfirmDialog>
        </Specimen>
    );
}

const TOO_MANY: UnlockFailure = {
    title: "Too many tries",
    detail: "Unlocking pauses after five failed tries. Wait a minute, then try again.",
};

interface UnlockState {
    passkey: boolean;
    passphrase: boolean;
    passkeyProblem: PasskeyProblem | null;
    wrongPassphrase: boolean;
    /** Opened from the lock button: no call waits. */
    idle?: boolean;
    failure?: UnlockFailure;
}

const UNLOCK_STATES: readonly (readonly [string, UnlockState])[] = [
    ["Both", { passkey: true, passphrase: true, passkeyProblem: null, wrongPassphrase: false }],
    ["Passkey", { passkey: true, passphrase: false, passkeyProblem: null, wrongPassphrase: false }],
    [
        "Passphrase",
        { passkey: false, passphrase: true, passkeyProblem: null, wrongPassphrase: false },
    ],
    [
        "Refused",
        { passkey: true, passphrase: true, passkeyProblem: "refused", wrongPassphrase: false },
    ],
    [
        "Untrusted certificate",
        {
            passkey: true,
            passphrase: true,
            passkeyProblem: "untrustedCertificate",
            wrongPassphrase: false,
        },
    ],
    [
        "Wrong passphrase",
        { passkey: true, passphrase: true, passkeyProblem: null, wrongPassphrase: true },
    ],
    [
        "Too many tries",
        {
            passkey: false,
            passphrase: true,
            passkeyProblem: null,
            wrongPassphrase: false,
            failure: TOO_MANY,
        },
    ],
    [
        "No call waiting",
        {
            passkey: true,
            passphrase: true,
            passkeyProblem: null,
            wrongPassphrase: false,
            idle: true,
        },
    ],
];

function UnlockSpecimens() {
    const [state, setState] = useState<UnlockState | null>(null);
    const [busy, setBusy] = useState<UnlockMethod | null>(null);
    const fail = (change: Partial<UnlockState>) => {
        later(() => {
            setBusy(null);
            setState((shown) => (shown === null ? null : { ...shown, ...change }));
        });
    };
    return (
        <Specimen title="Unlock dialog (passkey refuses, passphrase is wrong)">
            <div className={styles.row}>
                {UNLOCK_STATES.map(([name, preset]) => (
                    <Button
                        key={name}
                        small
                        onClick={() => {
                            setState(preset);
                        }}
                    >
                        {name}
                    </Button>
                ))}
            </div>
            <UnlockDialog
                open={state !== null}
                onCancel={() => {
                    setState(null);
                    setBusy(null);
                }}
                waiting={state?.idle !== true}
                cluster="prod-eu"
                failure={state?.failure ?? null}
                passkey={state?.passkey ?? false}
                passphrase={state?.passphrase ?? false}
                passkeyProblem={state?.passkeyProblem ?? null}
                wrongPassphrase={state?.wrongPassphrase ?? false}
                busy={busy}
                onPasskey={() => {
                    setBusy("passkey");
                    fail({ passkeyProblem: "refused" });
                }}
                onPassphrase={() => {
                    setBusy("passphrase");
                    fail({ wrongPassphrase: true });
                }}
            />
        </Specimen>
    );
}
