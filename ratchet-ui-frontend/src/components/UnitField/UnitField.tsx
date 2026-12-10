import type { ReactNode } from "react";
import { Field, inputClasses } from "../Field/Field";
import select from "../SelectField/SelectField.module.css";
import styles from "./UnitField.module.css";

interface UnitFieldProps {
    label: ReactNode;
    /** The amount as typed. */
    amount: string;
    onAmountChange: (amount: string) => void;
    /** The unit chosen: one of {@link units}' values. */
    unit: string;
    onUnitChange: (unit: string) => void;
    /** The units as value and label ("MB", "MB"). */
    units: readonly (readonly [string, string])[];
    /** The unit select's name for screen readers: "Retention unit". */
    unitLabel: string;
    placeholder?: string;
    help?: string;
    error?: string;
    disabled?: boolean;
}

/** A number with its unit beside it: a size in KB or MB, a time in hours or days. */
export function UnitField(props: UnitFieldProps) {
    const { label, amount, unit, units, unitLabel, help, error, disabled } = props;
    return (
        <Field label={label} help={help} error={error}>
            {(control) => (
                <div className={styles.row}>
                    <input
                        {...control}
                        className={inputClasses(error !== undefined, styles.amount)}
                        inputMode="numeric"
                        autoComplete="off"
                        placeholder={props.placeholder}
                        value={amount}
                        disabled={disabled}
                        onChange={(event) => {
                            props.onAmountChange(event.target.value);
                        }}
                    />
                    <select
                        aria-label={unitLabel}
                        className={inputClasses(false, select.select, styles.unit)}
                        value={unit}
                        disabled={disabled}
                        onChange={(event) => {
                            props.onUnitChange(event.target.value);
                        }}
                    >
                        {units.map(([value, text]) => (
                            <option key={value} value={value}>
                                {text}
                            </option>
                        ))}
                    </select>
                </div>
            )}
        </Field>
    );
}
