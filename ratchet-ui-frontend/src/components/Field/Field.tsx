import { useId, type ReactNode } from "react";
import styles from "./Field.module.css";

/** What a field's control takes so its label, help and error reach screen readers. */
export interface FieldControl {
    id: string;
    "aria-describedby": string | undefined;
    "aria-invalid": true | undefined;
}

interface FieldProps {
    /** Words, or words with a value in mono ("Type <code>orders.eu</code> to confirm"). */
    label: ReactNode;
    /** A line under the control: what to enter, or why. */
    help?: string | undefined;
    /** What is wrong with the value; marks the control invalid. */
    error?: string | undefined;
    /** The control, given the ids and states that tie it to the lines around it. */
    children: (control: FieldControl) => ReactNode;
}

/** A label above a control, and its help and error lines under it. */
export function Field({ label, help, error, children }: FieldProps) {
    const id = useId();
    const helpId = `${id}-help`;
    const errorId = `${id}-error`;
    const described = [help === undefined ? "" : helpId, error === undefined ? "" : errorId];
    return (
        <div className={styles.field}>
            <label className={styles.label} htmlFor={id}>
                {label}
            </label>
            {children({
                id,
                "aria-describedby": described.join(" ").trim() || undefined,
                "aria-invalid": error === undefined ? undefined : true,
            })}
            {help !== undefined && (
                <p className={styles.help} id={helpId}>
                    {help}
                </p>
            )}
            {error !== undefined && (
                <p className={styles.error} id={errorId}>
                    {error}
                </p>
            )}
        </div>
    );
}

/** The classes of a text control (an input, a select, a text area) in a field. */
export function inputClasses(invalid: boolean, ...more: (string | undefined)[]) {
    return [styles.input, invalid ? styles.invalid : "", ...more.map((c) => c ?? "")]
        .join(" ")
        .replace(/\s+/g, " ")
        .trim();
}
