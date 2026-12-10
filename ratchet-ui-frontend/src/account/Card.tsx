import { useId, type ReactNode } from "react";
import styles from "./account.module.css";

interface CardProps {
    title: string;
    /** A line under the title. */
    description?: ReactNode;
    /** Buttons at the right of the heading. */
    actions?: ReactNode;
    children: ReactNode;
}

/** One of the account page's cards: a heading, then its content. */
export function Card({ title, description, actions, children }: CardProps) {
    const titleId = useId();
    return (
        <section className={styles.card} aria-labelledby={titleId}>
            <div className={styles.cardHead}>
                <div className={styles.cardHeading}>
                    <h2 className={styles.cardTitle} id={titleId}>
                        {title}
                    </h2>
                    {description !== undefined && <p className={styles.muted}>{description}</p>}
                </div>
                {actions !== undefined && <div className={styles.row}>{actions}</div>}
            </div>
            {children}
        </section>
    );
}
