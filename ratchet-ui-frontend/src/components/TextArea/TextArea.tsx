import type { TextareaHTMLAttributes } from "react";
import { Field, inputClasses } from "../Field/Field";
import styles from "./TextArea.module.css";

interface TextAreaProps extends Omit<TextareaHTMLAttributes<HTMLTextAreaElement>, "id"> {
    label: string;
    /** A line under the field: what to enter, or why. */
    help?: string;
    /** What is wrong with the value; marks the field invalid. */
    error?: string;
    /** Prose in the sans font; by default the text is code (a PEM block, a config) in mono. */
    prose?: boolean;
}

/** A labeled text area, several lines high and taller by dragging, with help and error lines. */
export function TextArea({
    label,
    help,
    error,
    prose = false,
    rows = 6,
    className,
    ...area
}: TextAreaProps) {
    const font = prose ? styles.prose : styles.code;
    return (
        <Field label={label} help={help} error={error}>
            {(control) => (
                <textarea
                    spellCheck={prose}
                    {...area}
                    {...control}
                    rows={rows}
                    className={inputClasses(error !== undefined, styles.area, font, className)}
                />
            )}
        </Field>
    );
}
