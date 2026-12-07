import { useRouteError } from "react-router";
import { ApiProblem, NO_ANSWER } from "../api/problem";
import styles from "../layout/BarePage.module.css";

/** Boot failed: the backend could not be reached or answered an error. */
export function BootError() {
    const error = useRouteError();
    const message =
        error instanceof ApiProblem && error.status !== NO_ANSWER
            ? `The server answered ${error.status}: ${error.message}`
            : "The server cannot be reached.";
    return (
        <main className={styles.page}>
            <div className={styles.card}>
                <h1>Ratchet UI cannot start</h1>
                <p>{message}</p>
                <button
                    type="button"
                    onClick={() => {
                        window.location.reload();
                    }}
                >
                    Try again
                </button>
            </div>
        </main>
    );
}
