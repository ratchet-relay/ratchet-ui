import { Check, Copy } from "lucide-react";
import { useEffect, useState, type ReactNode } from "react";
import styles from "./CodeBlock.module.css";

/** How long the copy button shows that it copied. */
const COPIED_MS = 2000;

interface CodeBlockProps {
    /** The text, shown as is (a part still to fill in may be a {@link CodeSlot}). */
    children: ReactNode;
    /** Smaller text, for a long line shown as an example. */
    small?: boolean;
    /**
     * Puts a copy button inside the box, at its end: the text it copies, and what it is (for its
     * label, such as "redirect URI"). A null text shows the button disabled (the value is not
     * complete yet).
     */
    copy?: { text: string | null; what: string };
}

/** Text from a machine (a log line, a command, a PEM block), in a box, wrapping. */
export function CodeBlock({ children, small = false, copy }: CodeBlockProps) {
    const classes = `${styles.code} ${small ? styles.small : ""}`.trim();

    if (copy === undefined) {
        return <pre className={classes}>{children}</pre>;
    }

    return (
        <div className={`${classes} ${styles.withCopy}`}>
            <pre className={styles.text}>{children}</pre>
            {/* A new text starts a new button: "Copied" never shows for a text not copied. */}
            <CopyButton key={copy.text ?? ""} text={copy.text} what={copy.what} />
        </div>
    );
}

/** A part of a code block still to fill in, such as `<name>`: marked, so it never reads as a value. */
export function CodeSlot({ children }: { children: string }) {
    return <span className={styles.slot}>{children}</span>;
}

function CopyButton({ text, what }: { text: string | null; what: string }) {
    const [copied, setCopied] = useState(false);
    useEffect(() => {
        if (!copied) {
            return undefined;
        }

        const timer = setTimeout(() => {
            setCopied(false);
        }, COPIED_MS);
        return () => {
            clearTimeout(timer);
        };
    }, [copied]);
    const Icon = copied ? Check : Copy;
    return (
        <button
            type="button"
            className={styles.copy}
            disabled={text === null}
            aria-label={copied ? `Copied the ${what}` : `Copy the ${what}`}
            title={copied ? "Copied" : "Copy"}
            onClick={() => {
                if (text !== null) {
                    void navigator.clipboard.writeText(text).then(() => {
                        setCopied(true);
                    });
                }
            }}
        >
            <Icon aria-hidden size={16} />
        </button>
    );
}
