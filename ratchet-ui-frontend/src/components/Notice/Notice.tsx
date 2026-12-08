import { CircleAlert, CircleCheck, Info, TriangleAlert, type LucideIcon } from "lucide-react";
import type { ReactNode } from "react";
import styles from "./Notice.module.css";

export type NoticeTone = "info" | "success" | "warning" | "danger";

const ICONS: Record<NoticeTone, LucideIcon> = {
    info: Info,
    success: CircleCheck,
    warning: TriangleAlert,
    danger: CircleAlert,
};

interface NoticeProps {
    tone: NoticeTone;
    /** The notice's first line, in bold. */
    title?: string;
    /** Announce it when it appears (a result or a refusal); off for one that is there from the start. */
    live?: boolean;
    children?: ReactNode;
}

/** A box of text inside a page, its tone by color and icon. */
export function Notice({ tone, title, live = false, children }: NoticeProps) {
    const Icon = ICONS[tone];
    const role = live ? (tone === "danger" ? "alert" : "status") : undefined;
    return (
        <div className={`${styles.notice} ${styles[tone]}`} role={role}>
            <Icon className={styles.icon} aria-hidden="true" />
            <div className={styles.text}>
                {title !== undefined && <p className={styles.title}>{title}</p>}
                {children}
            </div>
        </div>
    );
}
