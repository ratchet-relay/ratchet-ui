import { CircleAlert, Info, TriangleAlert, type LucideIcon } from "lucide-react";
import type { ReactNode } from "react";
import styles from "./Banner.module.css";

export type BannerTone = "info" | "warning" | "danger";

const ICONS: Record<BannerTone, LucideIcon> = {
    info: Info,
    warning: TriangleAlert,
    danger: CircleAlert,
};

interface BannerProps {
    tone: BannerTone;
    /** A button or link at the end, such as Connect to a new cluster. */
    action?: ReactNode;
    children: ReactNode;
}

/**
 * A line across the top of the signed-in app, above the top bar: something about the whole UI, its
 * tone by color and icon. Danger is announced at once, the others politely.
 */
export function Banner({ tone, action, children }: BannerProps) {
    const Icon = ICONS[tone];
    return (
        <div
            className={`${styles.banner} ${styles[tone]}`}
            role={tone === "danger" ? "alert" : "status"}
        >
            <Icon className={styles.icon} aria-hidden="true" />
            <p className={styles.text}>{children}</p>
            {action}
        </div>
    );
}
