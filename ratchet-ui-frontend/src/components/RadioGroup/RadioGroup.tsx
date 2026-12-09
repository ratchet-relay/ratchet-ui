import { RadioGroup as Radix } from "radix-ui";
import { useId } from "react";
import styles from "./RadioGroup.module.css";

/** One option: its value, its label and, when it needs one, a line about it. */
export interface RadioOption {
    value: string;
    label: string;
    detail?: string;
}

interface RadioGroupProps {
    label: string;
    options: readonly RadioOption[];
    /** The picked option's value, or null before one is picked. */
    value: string | null;
    onValueChange: (value: string) => void;
    disabled?: boolean;
}

/** A choice among a few options, one radio button each (Radix); arrow keys move between them. */
export function RadioGroup({ label, options, value, onValueChange, disabled }: RadioGroupProps) {
    const id = useId();
    return (
        <div className={styles.field}>
            <span className={styles.label} id={id}>
                {label}
            </span>
            <Radix.Root
                className={styles.options}
                aria-labelledby={id}
                value={value ?? ""}
                onValueChange={onValueChange}
                disabled={disabled}
            >
                {options.map((option) => (
                    <Option key={option.value} id={`${id}-${option.value}`} option={option} />
                ))}
            </Radix.Root>
        </div>
    );
}

function Option({ id, option }: { id: string; option: RadioOption }) {
    const detailId = `${id}-detail`;
    return (
        <div className={styles.option}>
            <Radix.Item
                id={id}
                value={option.value}
                className={styles.radio}
                aria-describedby={option.detail === undefined ? undefined : detailId}
            >
                <Radix.Indicator className={styles.dot} />
            </Radix.Item>
            <div className={styles.text}>
                <label htmlFor={id}>{option.label}</label>
                {option.detail !== undefined && (
                    <span className={styles.detail} id={detailId}>
                        {option.detail}
                    </span>
                )}
            </div>
        </div>
    );
}
