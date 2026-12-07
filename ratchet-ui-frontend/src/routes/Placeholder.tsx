import styles from "./Placeholder.module.css";

interface PlaceholderProps {
    /** The page's title. */
    title: string;
    /** The slice that builds the page, such as `F5`. */
    slice: string;
}

/** A page that exists for routing and is filled by a later slice. */
export function Placeholder({ title, slice }: PlaceholderProps) {
    return (
        <>
            <header className={styles.header}>
                <h1>{title}</h1>
            </header>
            <p className={styles.text}>This page comes with {slice}.</p>
        </>
    );
}
