import type { ReactNode } from "react";
import styles from "./Badge.module.css";

export type BadgeTone = "neutral" | "success" | "warning" | "danger" | "info";

interface BadgeProps {
    tone?: BadgeTone;
    /** Always a word: color is never the only sign. */
    children: ReactNode;
}

/** A short state word: health, a state, a mode, a source. */
export function Badge({ tone = "neutral", children }: BadgeProps) {
    return <span className={`${styles.badge} ${styles[tone]}`}>{children}</span>;
}
