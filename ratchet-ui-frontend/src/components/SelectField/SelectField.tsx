import { useId, type SelectHTMLAttributes } from "react";
import fieldStyles from "../TextField/TextField.module.css";
import styles from "./SelectField.module.css";

interface SelectFieldProps extends Omit<SelectHTMLAttributes<HTMLSelectElement>, "id"> {
    label: string;
    /** The options as value and label. */
    options: readonly (readonly [string, string])[];
    help?: string;
}

/** A labeled choice from a short list, the browser's own select styled as a field. */
export function SelectField({ label, options, help, className, ...select }: SelectFieldProps) {
    const id = useId();
    return (
        <div className={fieldStyles.field}>
            <label className={fieldStyles.label} htmlFor={id}>
                {label}
            </label>
            <select
                {...select}
                id={id}
                className={`${fieldStyles.input} ${styles.select} ${className ?? ""}`.trim()}
                aria-describedby={help === undefined ? undefined : `${id}-help`}
            >
                {options.map(([value, text]) => (
                    <option key={value} value={value}>
                        {text}
                    </option>
                ))}
            </select>
            {help !== undefined && (
                <p className={fieldStyles.help} id={`${id}-help`}>
                    {help}
                </p>
            )}
        </div>
    );
}
