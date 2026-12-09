import { X } from "lucide-react";
import { AlertDialog } from "radix-ui";
import { useState, type ReactNode } from "react";
import { Button, IconButton } from "../Button/Button";
import dialog from "../Dialog/Dialog.module.css";
import { useDialogFocus } from "../Dialog/useDialogFocus";
import { describeFailure } from "../ErrorState/failure";
import { Notice } from "../Notice/Notice";
import { TextField } from "../TextField/TextField";
import styles from "./ConfirmDialog.module.css";

interface ConfirmDialogProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    /** The question: "Drop orders.eu.created?" */
    title: string;
    /** One line under it: what happens, and whether it can be undone. */
    description: ReactNode;
    /** What the action changes, such as the impact the backend gave (a `KeyValue`). */
    children?: ReactNode;
    /** The danger button: says the action ("Drop topic"). */
    confirmLabel: string;
    onConfirm: () => void;
    /** Text to type before the danger button works: the name of what goes. Matched exactly. */
    typed?: string;
    /** The call runs: the danger button shows it, and the dialog stays open. */
    busy?: boolean;
    /** What the call threw, if it failed: told in the dialog, which stays open. */
    error?: unknown;
}

/**
 * Asks before a destructive action (Radix AlertDialog): the question, what it changes, and a danger
 * button, perhaps behind typing a name. As tall as its content. Cancel, the close button and Escape
 * cancel, except while the call runs. Focus starts on Cancel, or on the field when one is asked.
 */
export function ConfirmDialog(props: ConfirmDialogProps) {
    const { open, onOpenChange, busy = false } = props;
    const focus = useDialogFocus();
    const cancel = () => {
        if (!busy) {
            onOpenChange(false);
        }
    };
    return (
        <AlertDialog.Root open={open} onOpenChange={onOpenChange}>
            <AlertDialog.Portal>
                <AlertDialog.Overlay className={dialog.overlay} />
                <AlertDialog.Content
                    className={`${dialog.dialog} ${dialog.fit}`}
                    {...focus}
                    onEscapeKeyDown={(event) => {
                        if (busy) {
                            event.preventDefault();
                        }
                    }}
                >
                    <Content {...props} busy={busy} onCancel={cancel} />
                </AlertDialog.Content>
            </AlertDialog.Portal>
        </AlertDialog.Root>
    );
}

interface ContentProps extends ConfirmDialogProps {
    busy: boolean;
    onCancel: () => void;
}

/** The dialog's inside: mounted while open, so the typed text starts empty each time. */
function Content(props: ContentProps) {
    const { title, description, children, confirmLabel, onConfirm, typed, busy, error } = props;
    const [text, setText] = useState("");
    const matches = typed === undefined || text === typed;
    return (
        <>
            <div className={dialog.head}>
                <div className={dialog.heading}>
                    <AlertDialog.Title className={dialog.title}>{title}</AlertDialog.Title>
                    <AlertDialog.Description className={dialog.description}>
                        {description}
                    </AlertDialog.Description>
                </div>
                <IconButton label="Close" size="small" onClick={props.onCancel}>
                    <X aria-hidden="true" />
                </IconButton>
            </div>
            <div className={dialog.body}>
                {children}
                {error !== undefined && error !== null && <Refusal error={error} />}
                {typed !== undefined && (
                    <TextField
                        data-first-focus
                        label={
                            <>
                                Type <code className={styles.name}>{typed}</code> to confirm
                            </>
                        }
                        className={styles.typed}
                        value={text}
                        autoComplete="off"
                        spellCheck={false}
                        onChange={(event) => {
                            setText(event.target.value);
                        }}
                    />
                )}
            </div>
            <div className={dialog.actions}>
                <AlertDialog.Cancel asChild>
                    <Button disabled={busy}>Cancel</Button>
                </AlertDialog.Cancel>
                <Button variant="danger" busy={busy} disabled={!matches} onClick={onConfirm}>
                    {confirmLabel}
                </Button>
            </div>
        </>
    );
}

/** Why the call failed, announced as it appears. */
function Refusal({ error }: { error: unknown }) {
    const failure = describeFailure(error);
    return (
        <Notice tone="danger" title={failure.title} live>
            {failure.detail}
        </Notice>
    );
}
