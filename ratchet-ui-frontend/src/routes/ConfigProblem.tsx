import type { Blocked } from "../api/values";
import { Button } from "../components/Button/Button";
import { ProductMark } from "../components/ProductMark/ProductMark";
import styles from "./ConfigProblem.module.css";

const RETRYING = "The app keeps trying to connect.";

/** Each problem's title, what it means, and whether the app retries by itself. */
const PROBLEMS: Record<Blocked, readonly [string, string, boolean]> = {
    databaseUnreachable: [
        "The database cannot be reached",
        "The database host cannot be found or reached from this app.",
        true,
    ],
    databaseAuthFailed: [
        "The database refused the sign-in",
        "The database server refused the user or password this app was started with.",
        true,
    ],
    databaseNotFound: [
        "The database does not exist",
        "The database this install uses is not on that server.",
        true,
    ],
    databaseTooOld: [
        "PostgreSQL is too old",
        "The database server runs a PostgreSQL older than 14.",
        true,
    ],
    cannotCreateTables: [
        "The database user cannot create tables",
        "The user this app signs in as lost the right to create tables.",
        true,
    ],
    migrationFailed: [
        "The tables could not be updated",
        "The database answered, but updating its tables failed.",
        true,
    ],
    databaseError: [
        "The database cannot be used",
        "Something else went wrong with the database.",
        true,
    ],
    masterKeyInvalid: [
        "The master key is not usable",
        "What is given is not a usable key: it must be 32 bytes of base64, or file: and a path to one.",
        false,
    ],
    masterKeyWrong: [
        "This is a different master key",
        "The key given is not the one this install was set up with. Stored certificates and keys cannot be read with it.",
        false,
    ],
};

/**
 * The app runs but cannot use its database or master key (`GET /api/setup` `blocked`): what is
 * wrong and what to do. No sign-in, no navigation.
 */
export function ConfigProblem({ reason }: { reason: Blocked }) {
    const [title, meaning, retrying] = PROBLEMS[reason];
    return (
        <main className={styles.page}>
            <ProductMark place="bare" />
            <div className={styles.card}>
                <p className={styles.kicker}>Configuration problem</p>
                <h1 className={styles.title}>{title}</h1>
                <p className={styles.text}>{meaning}</p>
                {retrying && <p className={styles.muted}>{RETRYING}</p>}
                <p className={styles.text}>
                    Check the app&apos;s log for details, fix the variable, and restart.
                </p>
                <div>
                    <Button
                        variant="primary"
                        onClick={() => {
                            window.location.reload();
                        }}
                    >
                        Reload
                    </Button>
                </div>
            </div>
        </main>
    );
}
