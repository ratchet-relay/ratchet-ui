import { Badge } from "../components/Badge/Badge";
import { KeyValue } from "../components/KeyValue/KeyValue";
import type { Session } from "../session/boot";
import styles from "./account.module.css";
import { Card } from "../components/Card/Card";
import { Passkeys } from "./Passkeys";
import { Passphrase } from "./Passphrase";

/** The Sign-in and unlock tab: how the user signs in, their passkeys and their passphrase. */
export function SignInAndUnlock({ session }: { session: Session }) {
    return (
        <div className={styles.stack}>
            <Methods session={session} />
            <Passkeys session={session} />
            <Passphrase session={session} />
        </div>
    );
}

/**
 * The login methods the user signs in with: providers linked, a local password set. Passkeys have
 * their own card.
 */
function Methods({ session }: { session: Session }) {
    const methods = session.methods.filter((m) => m.kind !== "passkey");
    const rows = methods.map((m) => {
        const value =
            m.kind === "local" ? (
                "Set"
            ) : (
                <span className={styles.row}>
                    <Badge tone="success">Linked</Badge>
                    {m.kind === null && <span className={styles.muted}>The method is gone</span>}
                </span>
            );
        return [m.kind === "local" ? "Password" : m.name, value] as const;
    });
    return (
        <Card title="Sign-in methods">
            {rows.length === 0 ? (
                <p className={styles.muted}>None besides passkeys.</p>
            ) : (
                <KeyValue rows={rows} />
            )}
        </Card>
    );
}
