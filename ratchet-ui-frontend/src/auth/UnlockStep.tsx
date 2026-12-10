import { KeyRound } from "lucide-react";
import { useState, type SyntheticEvent } from "react";
import { useLocation, useNavigate } from "react-router";
import { Button } from "../components/Button/Button";
import { Notice } from "../components/Notice/Notice";
import { TextField } from "../components/TextField/TextField";
import { PasskeyNotice } from "../components/UnlockDialog/UnlockDialog";
import { useLockState } from "../session/lock";
import { nextOf } from "../session/next";
import { dropUnlockStep } from "../session/unlockStep";
import { useReboot } from "../session/useBoot";
import { useUnlock } from "../session/useUnlock";
import styles from "./auth.module.css";

/**
 * The last step of a sign-in whose keys are still locked: unlock them with a passkey or the
 * passphrase, as the user has them, or skip; either way on to where the sign-in was going
 * (`?next=`). Skipped, the app opens locked, and the top bar's lock unlocks later.
 */
export function UnlockStep() {
    const navigate = useNavigate();
    const location = useLocation();
    const reboot = useReboot();
    const { methods } = useLockState();
    const [passphrase, setPassphrase] = useState("");
    const goOn = () => {
        dropUnlockStep();
        void navigate(nextOf(location.search) ?? "/", { replace: true });
    };
    const unlock = useUnlock({ onUnlocked: goOn, onSignedOut: () => void reboot() });

    function submit(event: SyntheticEvent) {
        event.preventDefault();

        if (unlock.busy === null && passphrase !== "") {
            unlock.withPassphrase(passphrase);
        }
    }

    return (
        <div className={styles.page}>
            <div className={styles.head}>
                <h1 className={styles.title}>Unlock your keys</h1>
                <p className={styles.muted}>
                    You are signed in. Your keys for clusters stay locked until you unlock them.
                </p>
            </div>
            {unlock.failure !== null && (
                <Notice tone="danger" title={unlock.failure.title} live>
                    <p>{unlock.failure.detail}</p>
                </Notice>
            )}
            {methods.passkey && unlock.passkeyProblem !== null && (
                <PasskeyNotice problem={unlock.passkeyProblem} passphrase={methods.passphrase} />
            )}
            {methods.passkey && (
                <Button
                    variant="primary"
                    block
                    busy={unlock.busy === "passkey"}
                    disabled={unlock.busy === "passphrase"}
                    onClick={unlock.withPasskey}
                >
                    {unlock.busy !== "passkey" && <KeyRound aria-hidden="true" />}
                    Unlock with a passkey
                </Button>
            )}
            {methods.passphrase && (
                <form className={styles.form} onSubmit={submit} noValidate>
                    {methods.passkey && (
                        <div className={styles.divider}>or with your passphrase</div>
                    )}
                    <TextField
                        label="Passphrase"
                        type="password"
                        autoComplete="current-password"
                        value={passphrase}
                        error={
                            unlock.wrongPassphrase
                                ? "That passphrase does not unlock your keys."
                                : undefined
                        }
                        onChange={(event) => {
                            setPassphrase(event.target.value);
                        }}
                    />
                    <Button
                        variant={methods.passkey ? "secondary" : "primary"}
                        type="submit"
                        block
                        busy={unlock.busy === "passphrase"}
                        disabled={unlock.busy === "passkey"}
                    >
                        Unlock with passphrase
                    </Button>
                </form>
            )}
            <div className={styles.actions}>
                <Button variant="ghost" disabled={unlock.busy !== null} onClick={goOn}>
                    Skip for now
                </Button>
            </div>
        </div>
    );
}
