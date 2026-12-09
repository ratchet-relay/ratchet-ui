import { useRef, type ReactNode } from "react";
import { CopyButton } from "../CopyButton/CopyButton";
import styles from "./CodeBlock.module.css";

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
    const shown = useRef<HTMLPreElement>(null);
    const classes = `${styles.code} ${small ? styles.small : ""}`.trim();

    if (copy === undefined) {
        return <pre className={classes}>{children}</pre>;
    }

    return (
        <div className={`${classes} ${styles.withCopy}`}>
            <pre ref={shown} className={styles.text}>
                {children}
            </pre>
            {/* A new text starts a new button: "Copied" never shows for a text not copied. */}
            <CopyButton key={copy.text ?? ""} text={copy.text} what={copy.what} target={shown} />
        </div>
    );
}

/** A part of a code block still to fill in, such as `<name>`: marked, so it never reads as a value. */
export function CodeSlot({ children }: { children: string }) {
    return <span className={styles.slot}>{children}</span>;
}
