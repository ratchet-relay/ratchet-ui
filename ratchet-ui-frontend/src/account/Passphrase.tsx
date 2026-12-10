import { useMutation } from "@tanstack/react-query";
import { useState } from "react";
import { api, done } from "../api/client";
import { ApiProblem } from "../api/problem";
import { say } from "../auth/words";
import { Button } from "../components/Button/Button";
import { ConfirmDialog } from "../components/ConfirmDialog/ConfirmDialog";
import { describeFailure } from "../components/ErrorState/failure";
import { FormDialog } from "../components/FormDialog/FormDialog";
import { Notice } from "../components/Notice/Notice";
import { TextField } from "../components/TextField/TextField";
import { useToast } from "../components/Toast/Toast";
import type { Session } from "../session/boot";
import { PASSPHRASE_HELP, passphraseProblem } from "../session/passphrase";
import { useReboot } from "../session/useBoot";
import styles from "./account.module.css";
import { Card } from "../components/Card/Card";

/** What the passphrase card is doing. */
type Doing = "none" | "set" | "remove";

/**
 * The passphrase: set or not, setting or changing it in a dialog, and removing it after a confirm.
 * A change needs the keys unlocked: when they are locked, the call meets a 423, the unlock dialog
 * opens, and the change goes on once unlocked.
 */
export function Passphrase({ session }: { session: Session }) {
    const [doing, setDoing] = useState<Doing>("none");
    const set = session.unlock.passphrase;
    const close = () => {
        setDoing("none");
    };
    return (
        <Card title="Passphrase">
            <p className={styles.text}>
                {set
                    ? "Set. Unlocks your keys where a passkey is not at hand."
                    : "Not set. A passphrase unlocks your keys where a passkey is not at hand."}
            </p>
            <div className={styles.row}>
                <Button
                    onClick={() => {
                        setDoing("set");
                    }}
                >
                    {set ? "Change passphrase" : "Set passphrase"}
                </Button>
                {set && (
                    <Button
                        variant="dangerOutline"
                        onClick={() => {
                            setDoing("remove");
                        }}
                    >
                        Remove passphrase
                    </Button>
                )}
            </div>
            {doing === "set" && <SetPassphrase replacing={set} onClose={close} />}
            {doing === "remove" && <RemovePassphrase onClose={close} />}
        </Card>
    );
}

interface SetPassphraseProps {
    /** A passphrase is set: this replaces it. */
    replacing: boolean;
    onClose: () => void;
}

/** The new passphrase, twice. */
function SetPassphrase({ replacing, onClose }: SetPassphraseProps) {
    const toast = useToast();
    const reboot = useReboot();
    const [passphrase, setPassphrase] = useState("");
    const [again, setAgain] = useState("");
    const [wrong, setWrong] = useState<string | null>(null);
    const save = useMutation({
        mutationFn: () => done(api.PUT("/api/session/passphrase", { body: { passphrase } })),
        onSuccess: async () => {
            await reboot();
            toast.success(replacing ? "Passphrase changed" : "Passphrase set");
            onClose();
        },
    });
    // The backend's own refusal of the passphrase (such as the sign-in password) goes under it.
    const refused =
        save.error instanceof ApiProblem && save.error.is("invalid")
            ? describeFailure(save.error).detail
            : undefined;
    return (
        <FormDialog
            open
            onOpenChange={(open) => {
                if (!open) {
                    onClose();
                }
            }}
            title={replacing ? "Change passphrase" : "Set passphrase"}
            description={
                replacing
                    ? "The new passphrase replaces the old one. Your keys stay as they are."
                    : undefined
            }
            submitLabel={replacing ? "Change passphrase" : "Set passphrase"}
            busy={save.isPending}
            onSubmit={() => {
                const found = passphraseProblem(passphrase, again);
                setWrong(found);

                if (found === null) {
                    save.mutate();
                }
            }}
        >
            <TextField
                data-first-focus
                label="New passphrase"
                type="password"
                autoComplete="new-password"
                help={PASSPHRASE_HELP}
                value={passphrase}
                error={refused === undefined ? undefined : `${refused}.`}
                onChange={(event) => {
                    setPassphrase(event.target.value);
                    save.reset();
                }}
            />
            <TextField
                label="Confirm passphrase"
                type="password"
                autoComplete="new-password"
                value={again}
                onChange={(event) => {
                    setAgain(event.target.value);
                    save.reset();
                }}
            />
            {wrong !== null && (
                <Notice tone="danger" live>
                    <p>{wrong}</p>
                </Notice>
            )}
            {wrong === null && save.isError && refused === undefined && (
                <Notice tone="danger" title="The passphrase was not changed" live>
                    <p>
                        {say(save.error, {
                            locked: "Your keys stayed locked. Unlock them, then try again.",
                        })}
                    </p>
                </Notice>
            )}
        </FormDialog>
    );
}

/** Removing the passphrase, after a confirm; refused when it is the last way to unlock. */
function RemovePassphrase({ onClose }: { onClose: () => void }) {
    const toast = useToast();
    const reboot = useReboot();
    const remove = useMutation({
        mutationFn: () => done(api.DELETE("/api/session/passphrase")),
        onSuccess: async () => {
            await reboot();
            toast.success("Passphrase removed");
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
            title="Remove your passphrase?"
            description="You unlock your keys with a passkey from then on."
            confirmLabel="Remove passphrase"
            busy={remove.isPending}
            error={last ? null : remove.error}
            onConfirm={() => {
                remove.mutate();
            }}
        >
            {last && (
                <Notice tone="danger" title="It is your last way to unlock" live>
                    Your stored keys need a way to unlock. Add a passkey that unlocks first.
                </Notice>
            )}
        </ConfirmDialog>
    );
}
