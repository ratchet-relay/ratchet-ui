import { RadioGroup as Radix } from "radix-ui";
import { useId, type ReactNode } from "react";
import styles from "./ChoiceCards.module.css";

/** One card: its value, title, one line about it and an icon. */
export interface Choice {
    value: string;
    title: string;
    detail: string;
    icon: ReactNode;
}

interface ChoiceCardsProps {
    label: string;
    choices: readonly Choice[];
    /** The picked card's value, or null before one is picked. */
    value: string | null;
    onValueChange: (value: string) => void;
}

/** A choice among a few options, as icon cards in a grid (a radio group to assistive tech). */
export function ChoiceCards({ label, choices, value, onValueChange }: ChoiceCardsProps) {
    const id = useId();
    return (
        <div className={styles.field}>
            <span className={styles.label} id={id}>
                {label}
            </span>
            <Radix.Root
                className={styles.grid}
                aria-labelledby={id}
                value={value ?? ""}
                onValueChange={onValueChange}
            >
                {choices.map((choice) => (
                    <Radix.Item key={choice.value} value={choice.value} className={styles.card}>
                        <span className={styles.icon}>{choice.icon}</span>
                        <span className={styles.text}>
                            <strong>{choice.title}</strong>
                            <span className={styles.detail}>{choice.detail}</span>
                        </span>
                    </Radix.Item>
                ))}
            </Radix.Root>
        </div>
    );
}
