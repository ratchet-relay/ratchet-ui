import { ExternalLink as Icon } from "lucide-react";
import type { ReactNode } from "react";
import styles from "./ExternalLink.module.css";

interface ExternalLinkProps {
    href: string;
    children: ReactNode;
}

/** A link to another site (a provider's own guide), opened in a new tab and marked as such. */
export function ExternalLink({ href, children }: ExternalLinkProps) {
    return (
        <a className={styles.link} href={href} target="_blank" rel="noreferrer">
            {children}
            <Icon className={styles.icon} aria-hidden="true" />
            <span className={styles.hidden}>(opens in a new tab)</span>
        </a>
    );
}
