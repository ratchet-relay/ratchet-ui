import type { SelectHTMLAttributes } from "react";
import { Field, inputClasses } from "../Field/Field";
import styles from "./SelectField.module.css";

interface SelectFieldProps extends Omit<SelectHTMLAttributes<HTMLSelectElement>, "id"> {
    label: string;
    /** The options as value and label. */
    options: readonly (readonly [string, string])[];
    help?: string;
}

/** A labeled choice from a short list, the browser's own select styled as a field. */
export function SelectField({ label, options, help, className, ...select }: SelectFieldProps) {
    return (
        <Field label={label} help={help}>
            {(control) => (
                <select
                    {...select}
                    {...control}
                    className={inputClasses(false, styles.select, className)}
                >
                    {options.map(([value, text]) => (
                        <option key={value} value={value}>
                            {text}
                        </option>
                    ))}
                </select>
            )}
        </Field>
    );
}
