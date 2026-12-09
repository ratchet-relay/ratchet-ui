import { Check, Copy, TriangleAlert } from "lucide-react";
import { useEffect, useState, type RefObject } from "react";
import { Tooltip } from "../Tooltip/Tooltip";
import styles from "./CopyButton.module.css";

/** How long the button shows how the copy went. */
export const COPY_RESULT_MS = 2000;

type Result = "none" | "copied" | "failed";

interface CopyButtonProps {
    /** The text to copy; null shows the button disabled (the value is not complete yet). */
    text: string | null;
    /** What the text is, for the button's label: "Copy the redirect URI". */
    what: string;
    /** The element showing the text: selected when the browser refuses the clipboard. */
    target: RefObject<HTMLElement | null>;
    /** Smaller, beside a value in a line of text. */
    small?: boolean;
}

/**
 * Copies a text. It shows a check for a moment when it copied; when the browser refuses the
 * clipboard (plain HTTP, a permission), a warning, and selects the text for the user to copy.
 */
export function CopyButton({ text, what, target, small = false }: CopyButtonProps) {
    const [result, setResult] = useState<Result>("none");
    useEffect(() => {
        if (result === "none") {
            return undefined;
        }

        const timer = setTimeout(() => {
            setResult("none");
        }, COPY_RESULT_MS);
        return () => {
            clearTimeout(timer);
        };
    }, [result]);
    const failed = () => {
        selectContents(target.current);
        setResult("failed");
    };
    const copy = (value: string) => {
        // Missing outside a secure context (plain HTTP), not only refused.
        const clipboard = navigator.clipboard as Clipboard | undefined;

        if (clipboard === undefined) {
            failed();
            return;
        }

        clipboard.writeText(value).then(() => {
            setResult("copied");
        }, failed);
    };
    const Icon = { none: Copy, copied: Check, failed: TriangleAlert }[result];
    const message = { none: "Copy", copied: "Copied", failed: failedMessage() }[result];
    const label = {
        none: `Copy the ${what}`,
        copied: `Copied the ${what}`,
        failed: `Couldn't copy the ${what}`,
    }[result];
    return (
        <>
            <Tooltip content={message} open={result === "none" ? undefined : true}>
                <button
                    type="button"
                    className={`${styles.copy} ${small ? styles.small : ""} ${styles[result]}`}
                    disabled={text === null}
                    aria-label={label}
                    onClick={() => {
                        if (text !== null) {
                            copy(text);
                        }
                    }}
                >
                    <Icon aria-hidden />
                </button>
            </Tooltip>
            <span className={styles.hidden} role="status">
                {result === "none" ? "" : message}
            </span>
        </>
    );
}

function failedMessage() {
    const key = /Mac|iPhone|iPad/.test(navigator.userAgent) ? "⌘C" : "Ctrl+C";
    return `Couldn't copy: the text is selected, press ${key}`;
}

function selectContents(element: HTMLElement | null) {
    const selection = window.getSelection();

    if (element !== null && selection !== null) {
        selection.selectAllChildren(element);
    }
}
