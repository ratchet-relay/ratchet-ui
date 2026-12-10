import { X } from "lucide-react";
import { Dialog } from "radix-ui";
import { useId, type ReactNode, type SyntheticEvent } from "react";
import { Button, IconButton } from "../Button/Button";
import dialog from "../Dialog/Dialog.module.css";
import { useDialogFocus } from "../Dialog/useDialogFocus";

interface FormDialogProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    title: string;
    /** One line under the title. */
    description?: ReactNode;
    /** The fields, and any notice about the last try. */
    children: ReactNode;
    /** The submit button: says the action ("Add passkey"). */
    submitLabel: string;
    /** Runs on the button or Enter in a field, unless the call runs. */
    onSubmit: () => void;
    /** The call runs: the button shows it, and the dialog stays open. */
    busy?: boolean;
    /** The work is done but the dialog has more to say: only a Done button, which closes it. */
    finished?: boolean;
}

/**
 * A short form in a dialog (Radix): a title, the fields, Cancel and the submit button. As tall as
 * its content, as the confirm dialog. Cancel, the close button and Escape close it, except while
 * the call runs. Focus starts on the first field (`data-first-focus`), else on the first control.
 */
export function FormDialog(props: FormDialogProps) {
    const { open, onOpenChange, busy = false } = props;
    const focus = useDialogFocus();
    return (
        <Dialog.Root
            open={open}
            onOpenChange={(next) => {
                if (!busy) {
                    onOpenChange(next);
                }
            }}
        >
            <Dialog.Portal>
                <Dialog.Overlay className={dialog.overlay} />
                <Dialog.Content
                    className={`${dialog.dialog} ${dialog.fit}`}
                    // Without a description, say so (Radix otherwise warns of a missing one).
                    {...(props.description === undefined ? { "aria-describedby": undefined } : {})}
                    {...focus}
                >
                    <Content {...props} busy={busy} />
                </Dialog.Content>
            </Dialog.Portal>
        </Dialog.Root>
    );
}

/** The dialog's inside: mounted while open, so each opening starts from the caller's state. */
function Content(props: FormDialogProps & { busy: boolean }) {
    const { title, description, children, submitLabel, onSubmit, busy, finished = false } = props;
    const formId = useId();
    const submit = (event: SyntheticEvent) => {
        event.preventDefault();

        if (!busy) {
            onSubmit();
        }
    };
    return (
        <>
            <div className={dialog.head}>
                <div className={dialog.heading}>
                    <Dialog.Title className={dialog.title}>{title}</Dialog.Title>
                    {description !== undefined && (
                        <Dialog.Description className={dialog.description}>
                            {description}
                        </Dialog.Description>
                    )}
                </div>
                <Dialog.Close asChild>
                    <IconButton label="Close" size="small" disabled={busy}>
                        <X aria-hidden="true" />
                    </IconButton>
                </Dialog.Close>
            </div>
            <form id={formId} className={dialog.body} onSubmit={submit} noValidate>
                {children}
            </form>
            <div className={dialog.actions}>
                {finished ? (
                    <Dialog.Close asChild>
                        <Button variant="primary">Done</Button>
                    </Dialog.Close>
                ) : (
                    <>
                        <Dialog.Close asChild>
                            <Button disabled={busy}>Cancel</Button>
                        </Dialog.Close>
                        <Button variant="primary" type="submit" form={formId} busy={busy}>
                            {submitLabel}
                        </Button>
                    </>
                )}
            </div>
        </>
    );
}
