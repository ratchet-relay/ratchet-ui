import { useId, type ReactNode } from "react";
import styles from "./Card.module.css";

interface CardProps {
    title: string;
    /** A line under the title. */
    description?: ReactNode;
    /** Buttons at the right of the heading. */
    actions?: ReactNode;
    children: ReactNode;
}

/** A part of a page in a raised box: a heading, then its content. */
export function Card({ title, description, actions, children }: CardProps) {
    const titleId = useId();
    return (
        <section className={styles.card} aria-labelledby={titleId}>
            <div className={styles.head}>
                <div className={styles.heading}>
                    <h2 className={styles.title} id={titleId}>
                        {title}
                    </h2>
                    {description !== undefined && (
                        <p className={styles.description}>{description}</p>
                    )}
                </div>
                {actions !== undefined && <div className={styles.actions}>{actions}</div>}
            </div>
            {children}
        </section>
    );
}
