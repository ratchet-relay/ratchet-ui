import styles from "./Spinner.module.css";

/** A turning ring, for a call under way; the words beside it say what runs. */
export function Spinner() {
    return <span className={styles.spinner} aria-hidden="true" />;
}
