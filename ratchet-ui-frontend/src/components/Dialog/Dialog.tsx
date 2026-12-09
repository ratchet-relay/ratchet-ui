import { X } from "lucide-react";
import { Dialog as Radix } from "radix-ui";
import type { ReactNode } from "react";
import { IconButton } from "../Button/Button";
import styles from "./Dialog.module.css";
import { useDialogFocus } from "./useDialogFocus";

interface DialogProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    title: string;
    /** The buttons at the bottom right. */
    actions: ReactNode;
    /** The content: it scrolls, so the dialog keeps its height. */
    children: ReactNode;
}

/** A modal dialog of fixed height: title and close at the top, a scrolling body, the actions. */
export function Dialog({ open, onOpenChange, title, actions, children }: DialogProps) {
    const focus = useDialogFocus();
    return (
        <Radix.Root open={open} onOpenChange={onOpenChange}>
            <Radix.Portal>
                <Radix.Overlay className={styles.overlay} />
                <Radix.Content className={styles.dialog} aria-describedby={undefined} {...focus}>
                    <div className={styles.head}>
                        <Radix.Title className={styles.title}>{title}</Radix.Title>
                        <Radix.Close asChild>
                            <IconButton label="Close" size="small">
                                <X aria-hidden="true" />
                            </IconButton>
                        </Radix.Close>
                    </div>
                    <div className={styles.body}>{children}</div>
                    <div className={styles.actions}>{actions}</div>
                </Radix.Content>
            </Radix.Portal>
        </Radix.Root>
    );
}
