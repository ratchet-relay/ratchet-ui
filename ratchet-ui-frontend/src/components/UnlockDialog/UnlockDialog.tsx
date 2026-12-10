import { KeyRound, X } from "lucide-react";
import { Dialog } from "radix-ui";
import { useId, useState, type SyntheticEvent } from "react";
import { Button, IconButton } from "../Button/Button";
import dialog from "../Dialog/Dialog.module.css";
import { useDialogFocus } from "../Dialog/useDialogFocus";
import { Notice } from "../Notice/Notice";
import { TextField } from "../TextField/TextField";
import styles from "./UnlockDialog.module.css";

/** Why a passkey did not unlock: the browser refused it, or it does not trust the certificate. */
export type PasskeyProblem = "refused" | "untrustedCertificate";

/** The method whose unlock runs. */
export type UnlockMethod = "passkey" | "passphrase";

interface UnlockDialogProps {
    open: boolean;
    /** Escape, the close button or Cancel. */
    onCancel: () => void;
    /** A call waits to run again once unlocked: the text says so. */
    waiting?: boolean;
    /** The cluster the waiting call was for, named in the text. */
    cluster?: string;
    /** Offer the passkey: the user has one and passkeys are on. */
    passkey: boolean;
    /** Offer the passphrase: the user has one. */
    passphrase: boolean;
    onPasskey: () => void;
    onPassphrase: (passphrase: string) => void;
    /** The unlock that runs: its button shows it, the other method's takes no clicks. */
    busy?: UnlockMethod | null;
    passkeyProblem?: PasskeyProblem | null;
    /** The passphrase given did not unlock the keys. */
    wrongPassphrase?: boolean;
    /** Any other failure of the unlock (too many tries, the server), in a notice. */
    failure?: UnlockFailure | null;
}

/** Why an unlock failed, in a notice above the methods. */
export interface UnlockFailure {
    title: string;
    detail: string;
}

/**
 * Asks for an unlock: the passkey, the passphrase, or both with "or" between them, as the user has
 * them. Shows only: `session/UnlockPrompt.tsx` opens it (on a 423, or from the lock button) and runs
 * the ceremonies. Focus starts on the passkey, else on the passphrase.
 */
export function UnlockDialog(props: UnlockDialogProps) {
    const { open, onCancel } = props;
    const focus = useDialogFocus();
    return (
        <Dialog.Root
            open={open}
            onOpenChange={(next) => {
                if (!next) {
                    onCancel();
                }
            }}
        >
            <Dialog.Portal>
                <Dialog.Overlay className={dialog.overlay} />
                <Dialog.Content className={`${dialog.dialog} ${dialog.fit}`} {...focus}>
                    <Content {...props} />
                </Dialog.Content>
            </Dialog.Portal>
        </Dialog.Root>
    );
}

/** The dialog's inside: mounted while open, so the passphrase starts empty each time. */
function Content(props: UnlockDialogProps) {
    const { cluster, passkey, passphrase, busy = null, passkeyProblem = null } = props;
    const { waiting = false, failure = null } = props;
    const formId = useId();
    const [text, setText] = useState("");
    const submit = (event: SyntheticEvent) => {
        event.preventDefault();

        if (busy === null && text !== "") {
            props.onPassphrase(text);
        }
    };
    return (
        <>
            <div className={dialog.head}>
                <Dialog.Title className={dialog.title}>Unlock your session</Dialog.Title>
                <Dialog.Close asChild>
                    <IconButton label="Close" size="small">
                        <X aria-hidden="true" />
                    </IconButton>
                </Dialog.Close>
            </div>
            <div className={dialog.body}>
                <Dialog.Description className={dialog.description}>
                    {waiting ? (
                        <>
                            Your keys are locked. Unlock to keep working
                            {cluster === undefined ? "" : ` on ${cluster}`}; the request that was
                            waiting runs once you are unlocked.
                        </>
                    ) : (
                        "Your keys are locked. Unlock to use your clusters."
                    )}
                </Dialog.Description>
                {failure !== null && (
                    <Notice tone="danger" title={failure.title} live>
                        {failure.detail}
                    </Notice>
                )}
                {passkey && passkeyProblem !== null && (
                    <PasskeyNotice problem={passkeyProblem} passphrase={passphrase} />
                )}
                {passkey && (
                    <Button
                        data-first-focus
                        variant="primary"
                        block
                        busy={busy === "passkey"}
                        disabled={busy === "passphrase"}
                        onClick={props.onPasskey}
                    >
                        {busy !== "passkey" && <KeyRound aria-hidden="true" />}
                        Unlock with a passkey
                    </Button>
                )}
                {passkey && passphrase && (
                    <div className={styles.divider} aria-hidden="true">
                        or
                    </div>
                )}
                {passphrase && (
                    <form id={formId} onSubmit={submit} noValidate>
                        <TextField
                            data-first-focus={passkey ? undefined : ""}
                            label="Passphrase"
                            type="password"
                            autoComplete="current-password"
                            value={text}
                            error={
                                props.wrongPassphrase === true
                                    ? "That passphrase does not unlock your keys."
                                    : undefined
                            }
                            onChange={(event) => {
                                setText(event.target.value);
                            }}
                        />
                    </form>
                )}
            </div>
            <div className={dialog.actions}>
                <Dialog.Close asChild>
                    <Button>Cancel</Button>
                </Dialog.Close>
                {passphrase && (
                    <Button
                        type="submit"
                        form={formId}
                        variant={passkey ? "secondary" : "primary"}
                        busy={busy === "passphrase"}
                        disabled={busy === "passkey"}
                    >
                        Unlock with passphrase
                    </Button>
                )}
            </div>
        </>
    );
}

export interface PasskeyNoticeProps {
    problem: PasskeyProblem;
    /** The user has a passphrase to turn to. */
    passphrase: boolean;
}

/** Why the passkey did not unlock, and the passphrase to use instead when there is one. */
export function PasskeyNotice({ problem, passphrase }: PasskeyNoticeProps) {
    if (problem === "untrustedCertificate") {
        return (
            <Notice tone="danger" title="Passkeys cannot work here" live>
                This browser does not trust this site&apos;s certificate, so passkeys cannot work
                here.{passphrase && " Use your passphrase."}
            </Notice>
        );
    }

    return (
        <Notice tone="danger" title="The browser refused the passkey" live>
            If it does not trust this site&apos;s certificate, passkeys cannot work here.
            {passphrase && " Use your passphrase instead."}
        </Notice>
    );
}
