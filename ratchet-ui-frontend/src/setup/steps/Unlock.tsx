import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { KeyRound } from "lucide-react";
import { useEffect, useRef, useState, type SyntheticEvent } from "react";
import { Navigate, useNavigate } from "react-router";
import { api, done, read } from "../../api/client";
import { Badge } from "../../components/Badge/Badge";
import { Button } from "../../components/Button/Button";
import { Notice } from "../../components/Notice/Notice";
import { Spinner } from "../../components/Spinner/Spinner";
import { TextField } from "../../components/TextField/TextField";
import { useReboot } from "../../session/useBoot";
import {
    create,
    failureOf,
    get,
    isBrowserRefusal,
    type OptionsJson,
} from "../../webauthn/webauthn";
import { PasskeyWarning } from "../PasskeyWarning";
import { SESSION_KEY } from "../queries";
import { needsToken, TOKEN_AGAIN } from "../setupSession";
import { SETUP_STATUS_KEY } from "../useSetupStatus";
import { WizardStep } from "../WizardStep";
import styles from "./steps.module.css";

/** The label of the passkey added here; the account page lists it. */
const PASSKEY_LABEL = "Added during setup";
const MIN_PASSPHRASE = 12;
const MAX_PASSPHRASE = 200;
/** Where Finish setup lands the first account. */
const LANDING = "/clusters";

/**
 * Adds a passkey in the backend's two ceremonies: the browser makes it, then uses it once so its
 * PRF output wraps the data key. Answers whether it unlocks (an authenticator without PRF gives a
 * passkey that only signs in).
 */
async function addPasskey(): Promise<boolean> {
    const options = await read(
        api.POST("/api/session/passkeys/options", { body: { label: PASSKEY_LABEL } }),
    );
    const made = await create(options.publicKey as OptionsJson);
    const registered = await read(
        api.POST("/api/session/passkeys", { body: { credential: made.credential, prf: null } }),
    );
    const used = await get(registered.publicKey as OptionsJson);
    const passkey = await read(
        api.POST("/api/session/passkeys/{id}/prf", {
            params: { path: { id: registered.id } },
            body: { credential: used.credential, prf: used.prf },
        }),
    );
    return passkey.unlocks;
}

/** Why a passphrase cannot be set as typed, or null. */
function passphraseProblem(passphrase: string, again: string): string | null {
    if (passphrase.length < MIN_PASSPHRASE) {
        return `The passphrase needs at least ${MIN_PASSPHRASE} characters.`;
    }

    if (passphrase.length > MAX_PASSPHRASE) {
        return `The passphrase has at most ${MAX_PASSPHRASE} characters.`;
    }

    return passphrase === again ? null : "The two passphrases do not match.";
}

/**
 * Step 10: a way to unlock the keys the UI keeps for clusters (a passkey with PRF, a passphrase).
 * Finish setup ends setup mode and lands on the Clusters page.
 */
export function Unlock() {
    const navigate = useNavigate();
    const queryClient = useQueryClient();
    const reboot = useReboot();
    const session = useQuery({
        queryKey: SESSION_KEY,
        queryFn: () => read(api.GET("/api/session")),
    });
    const refresh = async () => {
        await queryClient.invalidateQueries({ queryKey: SESSION_KEY });
        await queryClient.invalidateQueries({ queryKey: SETUP_STATUS_KEY });
    };
    const passkey = useMutation({ mutationFn: addPasskey, onSettled: refresh });
    const finish = useMutation({
        mutationFn: () => read(api.POST("/api/setup/finish")),
        onSuccess: async () => {
            await reboot();
            await navigate(LANDING, { replace: true });
        },
    });
    const passkeyResult = useRef<HTMLDivElement>(null);
    const settled = passkey.isSuccess || passkey.isError;
    useEffect(() => {
        if (settled) {
            passkeyResult.current?.scrollIntoView({ block: "nearest" });
        }
    }, [settled]);

    if ([session.error, passkey.error, finish.error].some(needsToken)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    const unlock = session.data?.unlock;
    const ready = unlock !== undefined && (unlock.passkeys > 0 || unlock.passphrase);
    const refusal = isBrowserRefusal(passkey.error) ? failureOf(passkey.error) : null;
    return (
        <WizardStep
            title="Unlock"
            intro="Your keys for clusters lock when your session does. Add a way to unlock them."
            reason={ready ? undefined : "Add a passkey or a passphrase to finish."}
            action={
                <Button
                    variant="primary"
                    disabled={!ready}
                    busy={finish.isPending}
                    onClick={() => {
                        finish.mutate();
                    }}
                >
                    Finish setup
                </Button>
            }
        >
            {session.isPending && (
                <p className={styles.inline}>
                    <Spinner />
                    Reading your session
                </p>
            )}
            {session.isError && (
                <Notice tone="danger" title="Your session cannot be read" live>
                    <p>{session.error.message}</p>
                </Notice>
            )}
            {unlock !== undefined && (
                <>
                    {unlock.passkeys === 0 && <PasskeyWarning />}
                    <div className={styles.box}>
                        <div className={styles.boxHead}>
                            <span className={styles.inline}>
                                <KeyRound aria-hidden size={18} />
                                <span className={styles.boxTitle}>Passkey</span>
                            </span>
                            <span className={styles.inline}>
                                {unlock.passkeys > 0 && <Badge tone="success">Added</Badge>}
                                {unlock.passkeys === 0 && passkey.isError && (
                                    <Badge tone="danger">Not added</Badge>
                                )}
                                {unlock.passkeys === 0 && (
                                    <Button
                                        variant="primary"
                                        small
                                        busy={passkey.isPending}
                                        onClick={() => {
                                            passkey.mutate();
                                        }}
                                    >
                                        Add a passkey
                                    </Button>
                                )}
                            </span>
                        </div>
                        <p className={styles.muted}>Recommended. Uses your device's screen lock.</p>
                        <div ref={passkeyResult}>
                            {refusal === "failedCert" && (
                                <Notice tone="danger" title="Passkeys cannot work here" live>
                                    <p>
                                        This browser does not trust this site's certificate, so
                                        passkeys cannot work here. Use your passphrase.
                                    </p>
                                </Notice>
                            )}
                            {refusal === "failed" && (
                                <Notice tone="danger" title="The browser refused the passkey" live>
                                    <p>
                                        If it does not trust this site's certificate, passkeys
                                        cannot work here. Use your passphrase instead.
                                    </p>
                                </Notice>
                            )}
                            {passkey.isError && refusal === null && (
                                <Notice tone="danger" title="The passkey was not added" live>
                                    <p>{passkey.error.message}</p>
                                </Notice>
                            )}
                            {passkey.data === false && (
                                <Notice tone="warning" title="This passkey only signs in" live>
                                    <p>
                                        Your device made the passkey without the PRF extension, so
                                        it cannot unlock your keys. Set a passphrase, or add a
                                        passkey from another device later.
                                    </p>
                                </Notice>
                            )}
                        </div>
                    </div>
                    <Passphrase set={unlock.passphrase} onSet={refresh} />
                    <Notice tone="info" title="Next: add the first cluster">
                        <p>
                            Until you do, other users can sign in but can do nothing here, and only
                            you can add a cluster.
                        </p>
                    </Notice>
                </>
            )}
            {finish.isError && (
                <Notice tone="danger" title="Setup was not finished" live>
                    <p>{finish.error.message}</p>
                </Notice>
            )}
        </WizardStep>
    );
}

interface PassphraseProps {
    set: boolean;
    onSet: () => Promise<void>;
}

/** The passphrase: set, or a form to set it. */
function Passphrase({ set, onSet }: PassphraseProps) {
    const [passphrase, setPassphrase] = useState("");
    const [again, setAgain] = useState("");
    const [wrong, setWrong] = useState<string | null>(null);
    const save = useMutation({
        mutationFn: () => done(api.PUT("/api/session/passphrase", { body: { passphrase } })),
        onSuccess: async () => {
            setPassphrase("");
            setAgain("");
            await onSet();
        },
    });

    if (needsToken(save.error)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        const found = passphraseProblem(passphrase, again);
        setWrong(found);

        if (found === null) {
            save.mutate();
        }
    }

    return (
        <div className={styles.box}>
            <div className={styles.boxHead}>
                <span className={styles.boxTitle}>Passphrase</span>
                {set && <Badge tone="success">Set</Badge>}
            </div>
            <p className={styles.muted}>For where a passkey is not at hand.</p>
            {!set && (
                <form className={styles.form} onSubmit={submit} noValidate>
                    <div className={styles.pair}>
                        <TextField
                            label="Passphrase"
                            type="password"
                            autoComplete="new-password"
                            placeholder="At least 12 characters"
                            help="Not your sign-in password."
                            value={passphrase}
                            onChange={(event) => {
                                setPassphrase(event.target.value);
                                save.reset();
                            }}
                        />
                        <TextField
                            label="Confirm passphrase"
                            type="password"
                            autoComplete="new-password"
                            value={again}
                            onChange={(event) => {
                                setAgain(event.target.value);
                                save.reset();
                            }}
                        />
                    </div>
                    <div>
                        <Button type="submit" busy={save.isPending}>
                            Set passphrase
                        </Button>
                    </div>
                    {wrong !== null && (
                        <Notice tone="danger" live>
                            <p>{wrong}</p>
                        </Notice>
                    )}
                    {save.isError && (
                        <Notice tone="danger" title="The passphrase was not set" live>
                            <p>{save.error.message}</p>
                        </Notice>
                    )}
                </form>
            )}
        </div>
    );
}
