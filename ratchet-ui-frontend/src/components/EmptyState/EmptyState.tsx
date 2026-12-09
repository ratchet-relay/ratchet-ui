import type { LucideIcon } from "lucide-react";
import type { ReactNode } from "react";
import styles from "./EmptyState.module.css";

/** Page: a page with nothing to list, in a dashed box. Section: a table or part of a page. */
export type EmptyStateSize = "page" | "section";

interface EmptyStateProps {
    title: string;
    /** One line: why it is empty, or what comes next. */
    text?: ReactNode;
    icon?: LucideIcon;
    /** What the user can do about it; only when they may (`/me`'s `can`). */
    action?: ReactNode;
    size?: EmptyStateSize;
    /** `alert` when it appears as the result of something that failed. */
    role?: "alert";
    /** Shown under the text: a detail such as a problem's reason. */
    children?: ReactNode;
}

/** Where a list or a page has nothing to show: a title, a line, and maybe an action. */
export function EmptyState({
    title,
    text,
    icon: Icon,
    action,
    size = "section",
    role,
    children,
}: EmptyStateProps) {
    const Heading = size === "page" ? "h2" : "h3";
    return (
        <div className={`${styles.empty} ${styles[size]}`} role={role}>
            {Icon !== undefined && <Icon className={styles.icon} aria-hidden="true" />}
            <Heading className={styles.title}>{title}</Heading>
            {text !== undefined && <p className={styles.text}>{text}</p>}
            {children}
            {action}
        </div>
    );
}
