import { useRef } from "react";
import { CopyButton } from "../CopyButton/CopyButton";
import styles from "./Copyable.module.css";

interface CopyableProps {
    /** The value, shown and copied as is. */
    value: string;
    /** What it is, for the button's label: "Copy the fingerprint". */
    what: string;
}

/** A value in a line of text (an id, a fingerprint, an address) with a copy button after it. */
export function Copyable({ value, what }: CopyableProps) {
    const shown = useRef<HTMLElement>(null);
    return (
        <span className={styles.copyable}>
            <code ref={shown} className={styles.value}>
                {value}
            </code>
            {/* A new value starts a new button: "Copied" never shows for a value not copied. */}
            <CopyButton key={value} text={value} what={what} target={shown} small />
        </span>
    );
}
