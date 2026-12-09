import { Check, TriangleAlert, X } from "lucide-react";
import { Toast as Radix } from "radix-ui";
import { createContext, useContext, useMemo, useRef, useState, type ReactNode } from "react";
import { IconButton } from "../Button/Button";
import styles from "./Toast.module.css";

/** How long a success toast stays. */
const SUCCESS_MS = 5000;

/** How long an error toast stays: longer, to read the reason. */
const ERROR_MS = 10_000;

/** What happened: a toast is named by its outcome, and an error is drawn in the danger colors. */
type ToastKind = "success" | "error";

interface ToastEntry {
    id: number;
    kind: ToastKind;
    title: string;
    detail: string | undefined;
}

/** Shows a toast: the outcome of a write, at the bottom right, above the page. */
export interface Toasts {
    /** A write worked. Announced politely; closes by itself after 5 seconds. */
    success: (title: string, detail?: string) => void;
    /**
     * A write failed and left the page as it was, and no place on the page fits the reason (a
     * button's or a menu's write; a form's or a dialog's failure goes in a notice there). Announced
     * at once; closes by itself after 10 seconds.
     */
    error: (title: string, detail?: string) => void;
}

const ToastContext = createContext<Toasts | null>(null);

/** Holds the app's toasts: one, around everything that shows them. */
export function ToastProvider({ children }: { children: ReactNode }) {
    const [entries, setEntries] = useState<ToastEntry[]>([]);
    const lastId = useRef(0);
    const toasts = useMemo<Toasts>(() => {
        const show = (kind: ToastKind, title: string, detail: string | undefined) => {
            lastId.current += 1;
            const entry: ToastEntry = { id: lastId.current, kind, title, detail };
            setEntries((current) => [...current, entry]);
        };
        return {
            success: (title, detail) => {
                show("success", title, detail);
            },
            error: (title, detail) => {
                show("error", title, detail);
            },
        };
    }, []);
    const remove = (id: number) => {
        setEntries((current) => current.filter((entry) => entry.id !== id));
    };
    return (
        <ToastContext value={toasts}>
            <Radix.Provider label="Notification" swipeDirection="right">
                {children}
                {entries.map((entry) => (
                    <ToastItem
                        key={entry.id}
                        entry={entry}
                        onClosed={() => {
                            remove(entry.id);
                        }}
                    />
                ))}
                <Radix.Viewport className={styles.viewport} />
            </Radix.Provider>
        </ToastContext>
    );
}

/** The app's toasts; only under a {@link ToastProvider}. */
export function useToast(): Toasts {
    const toasts = useContext(ToastContext);

    if (toasts === null) {
        throw new Error("useToast outside a ToastProvider");
    }

    return toasts;
}

function ToastItem({ entry, onClosed }: { entry: ToastEntry; onClosed: () => void }) {
    const error = entry.kind === "error";
    const Icon = error ? TriangleAlert : Check;
    return (
        <Radix.Root
            className={`${styles.toast} ${styles[entry.kind]}`}
            type={error ? "foreground" : "background"}
            duration={error ? ERROR_MS : SUCCESS_MS}
            onOpenChange={(open) => {
                if (!open) {
                    onClosed();
                }
            }}
        >
            <Icon className={styles.icon} aria-hidden="true" />
            <div className={styles.text}>
                <Radix.Title className={styles.title}>{entry.title}</Radix.Title>
                {entry.detail !== undefined && (
                    <Radix.Description>{entry.detail}</Radix.Description>
                )}
            </div>
            <Radix.Close asChild>
                <IconButton label="Dismiss" size="xsmall">
                    <X aria-hidden="true" />
                </IconButton>
            </Radix.Close>
        </Radix.Root>
    );
}
