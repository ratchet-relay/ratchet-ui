import { UnlockDialog } from "../components/UnlockDialog/UnlockDialog";
import { endUnlock, useLockState } from "./lock";
import { useUnlock } from "./useUnlock";

/**
 * The one unlock dialog of the app, opened through `lock.ts` (a call that met locked keys, the lock
 * button). Runs the passkey ceremony or sends the passphrase (`useUnlock.ts`); on success the
 * waiting calls run again.
 */
export function UnlockPrompt() {
    const { prompt } = useLockState();
    const unlock = useUnlock({
        onUnlocked: () => {
            unlock.reset();
            endUnlock(true);
        },
        // The waiting calls get their 401 too; boot sends the user to sign in.
        onSignedOut: () => {
            unlock.reset();
            endUnlock(false);
        },
    });
    return (
        <UnlockDialog
            open={prompt !== null}
            onCancel={() => {
                unlock.reset();
                endUnlock(false);
            }}
            waiting={prompt?.waiting ?? false}
            passkey={prompt?.methods.passkey ?? false}
            passphrase={prompt?.methods.passphrase ?? false}
            busy={unlock.busy}
            passkeyProblem={unlock.passkeyProblem}
            wrongPassphrase={unlock.wrongPassphrase}
            failure={unlock.failure}
            onPasskey={unlock.withPasskey}
            onPassphrase={unlock.withPassphrase}
        />
    );
}
