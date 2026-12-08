import { Check } from "lucide-react";
import { Checkbox as Radix } from "radix-ui";
import { useId, type ReactNode } from "react";
import styles from "./Checkbox.module.css";

interface CheckboxProps {
    checked: boolean;
    onCheckedChange: (checked: boolean) => void;
    /** Larger, with the label in bold: an acknowledgment the user must give. */
    strong?: boolean;
    disabled?: boolean;
    children: ReactNode;
}

/** A checkbox with its label beside it (Radix, so it looks the same in every browser). */
export function Checkbox({
    checked,
    onCheckedChange,
    strong = false,
    disabled,
    children,
}: CheckboxProps) {
    const id = useId();
    return (
        <div className={`${styles.check} ${strong ? styles.strong : ""}`.trim()}>
            <Radix.Root
                id={id}
                className={styles.box}
                checked={checked}
                disabled={disabled}
                onCheckedChange={(state) => {
                    onCheckedChange(state === true);
                }}
            >
                <Radix.Indicator className={styles.indicator}>
                    <Check aria-hidden="true" />
                </Radix.Indicator>
            </Radix.Root>
            <label htmlFor={id}>{children}</label>
        </div>
    );
}
