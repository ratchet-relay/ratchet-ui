import { Switch as Radix } from "radix-ui";
import { useId } from "react";
import styles from "./Switch.module.css";

interface SwitchProps {
    checked: boolean;
    onCheckedChange: (checked: boolean) => void;
    label: string;
    /** A line under the label: what turning it on means. */
    description?: string;
    disabled?: boolean;
}

/** An on/off setting: its label and description at the left, the switch at the right. */
export function Switch({ checked, onCheckedChange, label, description, disabled }: SwitchProps) {
    const id = useId();
    return (
        <div className={styles.row}>
            <div className={styles.text}>
                <label className={styles.label} htmlFor={id}>
                    {label}
                </label>
                {description !== undefined && (
                    <p className={styles.description} id={`${id}-description`}>
                        {description}
                    </p>
                )}
            </div>
            <Radix.Root
                id={id}
                className={styles.switch}
                checked={checked}
                disabled={disabled}
                aria-describedby={description === undefined ? undefined : `${id}-description`}
                onCheckedChange={onCheckedChange}
            >
                <Radix.Thumb className={styles.thumb} />
            </Radix.Root>
        </div>
    );
}
