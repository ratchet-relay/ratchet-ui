import { Link } from "react-router";
import styles from "./Placeholder.module.css";

/** Any address the app does not know. */
export function NotFound() {
    return (
        <>
            <header className={styles.header}>
                <h1>Page not found</h1>
            </header>
            <p className={styles.text}>
                Nothing is at this address. <Link to="/">Go to the start page</Link>.
            </p>
        </>
    );
}
