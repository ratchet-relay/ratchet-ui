import type { InputHTMLAttributes, ReactNode } from "react";
import { Field, inputClasses } from "../Field/Field";

interface TextFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, "id"> {
    label: ReactNode;
    /** A line under the field: what to enter, or why. */
    help?: string;
    /** What is wrong with the value; marks the field invalid. */
    error?: string;
}

/** A labeled input with its help and error lines, tied to it for screen readers. */
export function TextField({ label, help, error, className, ...input }: TextFieldProps) {
    return (
        <Field label={label} help={help} error={error}>
            {(control) => (
                <input
                    {...input}
                    {...control}
                    className={inputClasses(error !== undefined, className)}
                />
            )}
        </Field>
    );
}
