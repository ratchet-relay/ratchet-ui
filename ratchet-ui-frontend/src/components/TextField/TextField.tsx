import { useId, type InputHTMLAttributes } from "react";
import styles from "./TextField.module.css";

interface TextFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, "id"> {
    label: string;
    /** A line under the field: what to enter, or why. */
    help?: string;
    /** What is wrong with the value; marks the field invalid. */
    error?: string;
}

/** A labeled input with its help and error lines, tied to it for screen readers. */
export function TextField({ label, help, error, className, ...input }: TextFieldProps) {
    const id = useId();
    const helpId = `${id}-help`;
    const errorId = `${id}-error`;
    const described = [help === undefined ? "" : helpId, error === undefined ? "" : errorId];
    const classes = [styles.input, error === undefined ? "" : styles.invalid, className ?? ""];
    return (
        <div className={styles.field}>
            <label className={styles.label} htmlFor={id}>
                {label}
            </label>
            <input
                {...input}
                id={id}
                className={classes.join(" ").trim()}
                aria-invalid={error === undefined ? undefined : true}
                aria-describedby={described.join(" ").trim() || undefined}
            />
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
