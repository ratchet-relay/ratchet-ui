import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { KeyRound, Plus } from "lucide-react";
import { useState } from "react";
import { api, done, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import { say } from "../auth/words";
import { Badge } from "../components/Badge/Badge";
import { Button } from "../components/Button/Button";
import { ConfirmDialog } from "../components/ConfirmDialog/ConfirmDialog";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { FormDialog } from "../components/FormDialog/FormDialog";
import { SectionLoader } from "../components/Loader/Loader";
import { MenuItem, MenuSeparator, RowMenu } from "../components/Menu/Menu";
import { Notice } from "../components/Notice/Notice";
import { Table, type Column } from "../components/Table/Table";
import { TextField } from "../components/TextField/TextField";
import { useToast } from "../components/Toast/Toast";
import type { Session } from "../session/boot";
import { enrollPasskey, type Passkey } from "../session/passkeys";
import { useReboot } from "../session/useBoot";
import { failureOf, isBrowserRefusal } from "../webauthn/webauthn";
import { Card } from "../components/Card/Card";
import { day, moment } from "./dates";

/** The query key of the user's passkeys. */
export const PASSKEYS_KEY = ["session", "passkeys"] as const;

const LABEL_MAX = 100;
const DESCRIPTION = "Sign in, and unlock your cluster keys, with a passkey.";

const COLUMNS: readonly Column<Passkey>[] = [
    { key: "label", header: "Passkey", cell: (p) => p.label, sortValue: (p) => p.label },
    { key: "added", header: "Added", cell: (p) => day(p.createdAt), sortValue: (p) => p.createdAt },
    {
        key: "used",
        header: "Last used",
        cell: (p) =>
            p.lastUsedAt === null || p.lastUsedAt === undefined ? "Never" : moment(p.lastUsedAt),
        sortValue: (p) => p.lastUsedAt ?? "",
    },
    {
        key: "unlocks",
        header: "Unlocks keys",
        cell: (p) => (p.unlocks ? <Badge tone="success">Yes</Badge> : <Badge>No</Badge>),
    },
    { key: "synced", header: "Synced", cell: (p) => (p.backedUp ? "Yes" : "No") },
];

/** What the passkeys card is doing: nothing, adding one, or renaming or removing one. */
type Doing = { kind: "none" } | { kind: "add" } | { kind: "rename" | "remove"; passkey: Passkey };

/** The user's passkeys: a table with Add passkey, and each row's Rename and Remove. */
export function Passkeys({ session }: { session: Session }) {
    const passkeys = useQuery({
        queryKey: PASSKEYS_KEY,
        queryFn: () => read(api.GET("/api/session/passkeys")),
    });
    const [doing, setDoing] = useState<Doing>({ kind: "none" });
    const close = () => {
        setDoing({ kind: "none" });
    };
    const add = (
        <Button
            small
            onClick={() => {
                setDoing({ kind: "add" });
            }}
        >
            <Plus aria-hidden="true" />
            Add passkey
        </Button>
    );
    const list = passkeys.data ?? [];
    return (
        <>
            {passkeys.isPending && (
                <Card title="Passkeys" description={DESCRIPTION}>
                    <SectionLoader label="Loading your passkeys" />
                </Card>
            )}
            {passkeys.isError && (
                <Card title="Passkeys" description={DESCRIPTION}>
                    <ErrorState
                        error={passkeys.error}
                        size="section"
                        retrying={passkeys.isFetching}
                        onRetry={() => void passkeys.refetch()}
                    />
                </Card>
            )}
            {passkeys.isSuccess && list.length === 0 && (
                <Card title="Passkeys" description={DESCRIPTION}>
                    <EmptyState
                        size="section"
                        icon={KeyRound}
                        title="No passkeys yet"
                        text="A passkey uses your device's screen lock. Most also unlock your keys."
                        action={add}
                    />
                </Card>
            )}
            {passkeys.isSuccess && list.length > 0 && (
                <Table
                    title="Passkeys"
                    description={DESCRIPTION}
                    actions={add}
                    columns={COLUMNS}
                    rows={list}
                    rowKey={(p) => String(p.id)}
                    rowMenu={(p) => (
                        <RowMenu name={p.label}>
                            <MenuItem
                                onSelect={() => {
                                    setDoing({ kind: "rename", passkey: p });
                                }}
                            >
                                Rename
                            </MenuItem>
                            <MenuSeparator />
                            <MenuItem
                                danger
                                onSelect={() => {
                                    setDoing({ kind: "remove", passkey: p });
                                }}
                            >
                                Remove
                            </MenuItem>
                        </RowMenu>
                    )}
                />
            )}
            {doing.kind === "add" && <AddPasskey onClose={close} />}
            {doing.kind === "rename" && <RenamePasskey passkey={doing.passkey} onClose={close} />}
            {doing.kind === "remove" && (
                <RemovePasskey
                    passkey={doing.passkey}
                    others={list.filter((p) => p.id !== doing.passkey.id && p.unlocks).length}
                    passphrase={session.unlock.passphrase}
                    onClose={close}
                />
            )}
        </>
    );
}

/** After a change: the list again, and the session's unlock state (what unlocks, and the lock). */
function useRefresh(): () => Promise<void> {
    const queryClient = useQueryClient();
    const reboot = useReboot();
    return async () => {
        await queryClient.invalidateQueries({ queryKey: PASSKEYS_KEY });
        await reboot();
    };
}

/** Why a label cannot be used, or null. */
function labelProblem(label: string): string | null {
    const length = label.trim().length;

    if (length === 0) {
        return "Give the passkey a name.";
    }

    return length > LABEL_MAX ? `A name has at most ${LABEL_MAX} characters.` : null;
}

/**
 * Adding a passkey: a name, then the browser's two ceremonies with the dialog open. A passkey that
 * only signs in is added too, and the dialog says so until closed.
 */
function AddPasskey({ onClose }: { onClose: () => void }) {
    const toast = useToast();
    const refresh = useRefresh();
    const [label, setLabel] = useState("");
    const [wrong, setWrong] = useState<string | null>(null);
    const enroll = useMutation({
        mutationFn: () => enrollPasskey(label.trim()),
        onSuccess: async (passkey) => {
            await refresh();

            if (passkey.unlocks) {
                toast.success(
                    "Passkey added",
                    `${passkey.label} signs you in and unlocks your keys.`,
                );
                onClose();
            }
        },
    });
    const signsInOnly = enroll.data?.unlocks === false;
    return (
        <FormDialog
            open
            onOpenChange={(open) => {
                if (!open) {
                    onClose();
                }
            }}
            title="Add passkey"
            description="Your browser asks for the device's screen lock, twice: to make the passkey, then to use it once."
            submitLabel="Add passkey"
            busy={enroll.isPending}
            finished={signsInOnly}
            onSubmit={() => {
                const found = labelProblem(label);
                setWrong(found);

                if (found === null) {
                    enroll.mutate();
                }
            }}
        >
            <TextField
                data-first-focus
                label="Name"
                placeholder="Work laptop"
                help="So you can tell your passkeys apart."
                value={label}
                error={wrong ?? undefined}
                disabled={enroll.isPending || signsInOnly}
                onChange={(event) => {
                    setLabel(event.target.value);
                    setWrong(null);
                }}
            />
            {enroll.isError && <EnrollFailure error={enroll.error} />}
            {signsInOnly && (
                <Notice tone="warning" title="This passkey only signs in" live>
                    <p>
                        Your device made the passkey without the PRF extension, so it cannot unlock
                        your keys. Unlock with your passphrase or another passkey.
                    </p>
                </Notice>
            )}
        </FormDialog>
    );
}

/** Why a passkey was not added: the browser refused, or the backend. */
function EnrollFailure({ error }: { error: Error }) {
    if (isBrowserRefusal(error) && failureOf(error) === "failedCert") {
        return (
            <Notice tone="danger" title="Passkeys cannot work here" live>
                <p>
                    This browser does not trust this site's certificate, so passkeys cannot work
                    here.
                </p>
            </Notice>
        );
    }

    if (isBrowserRefusal(error)) {
        return (
            <Notice tone="danger" title="The browser refused the passkey" live>
                <p>
                    It was canceled, or timed out. If the browser does not trust this site's
                    certificate, passkeys cannot work here.
                </p>
            </Notice>
        );
    }

    return (
        <Notice tone="danger" title="The passkey was not added" live>
            <p>
                {say(error, {
                    locked: "Your keys stayed locked. Unlock them, then add the passkey.",
                    webauthnFailed: "The passkey's answer did not check out. Try again.",
                    state: "The browser took too long. Try again.",
                })}
            </p>
        </Notice>
    );
}

interface RenamePasskeyProps {
    passkey: Passkey;
    onClose: () => void;
}

/** Renaming a passkey: its label only. */
function RenamePasskey({ passkey, onClose }: RenamePasskeyProps) {
    const toast = useToast();
    const queryClient = useQueryClient();
    const [label, setLabel] = useState(passkey.label);
    const [wrong, setWrong] = useState<string | null>(null);
    const rename = useMutation({
        mutationFn: () =>
            read(
                api.PATCH("/api/session/passkeys/{id}", {
                    params: { path: { id: passkey.id } },
                    body: { label: label.trim() },
                }),
            ),
        onSuccess: async (renamed) => {
            await queryClient.invalidateQueries({ queryKey: PASSKEYS_KEY });
            toast.success("Passkey renamed", `It is now ${renamed.label}.`);
            onClose();
        },
    });
    return (
        <FormDialog
            open
            onOpenChange={(open) => {
                if (!open) {
                    onClose();
                }
            }}
            title={`Rename passkey "${passkey.label}"`}
            submitLabel="Rename"
            busy={rename.isPending}
            onSubmit={() => {
                const found = labelProblem(label);
                setWrong(found);

                if (found === null) {
                    rename.mutate();
                }
            }}
        >
            <TextField
                data-first-focus
                label="Name"
                value={label}
                error={wrong ?? undefined}
                onChange={(event) => {
                    setLabel(event.target.value);
                    setWrong(null);
                }}
            />
            {rename.isError && (
                <Notice tone="danger" title="The passkey was not renamed" live>
                    <p>{say(rename.error, { notFound: "That passkey is gone." })}</p>
                </Notice>
            )}
        </FormDialog>
    );
}

interface RemovePasskeyProps {
    passkey: Passkey;
    /** How many of the user's other passkeys unlock. */
    others: number;
    /** The user has a passphrase. */
    passphrase: boolean;
    onClose: () => void;
}

/** Removing a passkey, after a confirm that says what still unlocks. */
function RemovePasskey({ passkey, others, passphrase, onClose }: RemovePasskeyProps) {
    const toast = useToast();
    const refresh = useRefresh();
    const remove = useMutation({
        mutationFn: () =>
            done(
                api.DELETE("/api/session/passkeys/{id}", {
                    params: { path: { id: passkey.id } },
                }),
            ),
        onSuccess: async () => {
            await refresh();
            toast.success("Passkey removed", `${passkey.label} no longer signs you in.`);
            onClose();
        },
    });
    const last = remove.error instanceof ApiProblem && remove.error.is("lastUnlockMethod");
    return (
        <ConfirmDialog
            open
            onOpenChange={(open) => {
                if (!open) {
                    onClose();
                }
            }}
            title={`Remove passkey "${passkey.label}"?`}
            description={stillUnlocks(passkey, others, passphrase)}
            confirmLabel="Remove passkey"
            busy={remove.isPending}
            error={last ? null : remove.error}
            onConfirm={() => {
                remove.mutate();
            }}
        >
            {last && (
                <Notice tone="danger" title="It is your last way to unlock" live>
                    Your stored keys need a way to unlock. Set a passphrase or add another passkey
                    first.
                </Notice>
            )}
        </ConfirmDialog>
    );
}

/** What still unlocks once a passkey goes. */
function stillUnlocks(passkey: Passkey, others: number, passphrase: boolean): string {
    if (!passkey.unlocks) {
        return "It only signs you in: your keys do not depend on it.";
    }

    const ways = [
        others === 1 ? "your other passkey" : others > 1 ? "your other passkeys" : null,
        passphrase ? "your passphrase" : null,
    ].filter((way) => way !== null);

    if (ways.length === 0) {
        return "It is your only way to unlock your keys.";
    }

    return `You can still unlock with ${ways.join(" and ")}.`;
}
