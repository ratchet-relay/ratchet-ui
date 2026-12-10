import { useMutation } from "@tanstack/react-query";
import { KeyRound } from "lucide-react";
import { useEffect, useState, type SyntheticEvent } from "react";
import { Link, useLocation } from "react-router";
import { api, read } from "../api/client";
import type { ProviderLogo as Logo } from "../api/values";
import { Button } from "../components/Button/Button";
import { Notice } from "../components/Notice/Notice";
import { ProviderButton } from "../components/ProviderButton/ProviderButton";
import { TextField } from "../components/TextField/TextField";
import { keepNext, nextOf } from "../session/next";
import { expectUnlockStep } from "../session/unlockStep";
import { useReboot } from "../session/useBoot";
import { failureOf, get, isBrowserRefusal, type OptionsJson } from "../webauthn/webauthn";
import styles from "./auth.module.css";
import { type Methods, WithMethods } from "./Methods";
import { useSignInResult } from "./signInResult";
import { say } from "./words";

/**
 * The sign-in page: a passkey, a button per provider, the e-mail and password form. A sign-in made
 * here ends with the unlock step when its keys are still locked.
 */
export function SignIn() {
    useEffect(() => {
        expectUnlockStep();
    }, []);
    return (
        <div className={styles.page}>
            <h1 className={styles.title}>Sign in</h1>
            <WithMethods>{(methods) => <SignInWith methods={methods} />}</WithMethods>
        </div>
    );
}

function SignInWith({ methods }: { methods: Methods }) {
    const location = useLocation();
    const next = nextOf(location.search);
    const result = useSignInResult();
    const providers = methods.methods.filter(
        (m) => (m.kind === "oidc" || m.kind === "github") && m.signInUrl !== null,
    );
    const nothing = !methods.localSignIn && !methods.passkeySignIn && providers.length === 0;
    return (
        <>
            {result !== null && (
                <Notice tone="danger" title="Not signed in" live>
                    <p>{result}</p>
                </Notice>
            )}
            {nothing && (
                <Notice tone="warning" title="No way to sign in is on">
                    <p>Ask an admin to turn a sign-in method on.</p>
                </Notice>
            )}
            {methods.passkeySignIn && <PasskeySignIn />}
            {providers.length > 0 && (
                <div className={styles.stack}>
                    {providers.map((m) => (
                        <ProviderButton
                            key={m.slug}
                            href={m.signInUrl ?? ""}
                            name={m.name}
                            logo={(m.logo ?? null) as Logo | null}
                            onClick={() => {
                                keepNext(next);
                            }}
                        />
                    ))}
                </div>
            )}
            {methods.localSignIn && (
                <PasswordSignIn
                    divided={methods.passkeySignIn || providers.length > 0}
                    primary={!methods.passkeySignIn}
                    reset={methods.passwordReset}
                />
            )}
            {methods.localRegistration && (
                <p className={styles.muted}>
                    New here? <Link to="/register">Create an account</Link>
                    {methods.registration === "approval" ? "; an admin approves it." : "."}
                </p>
            )}
        </>
    );
}

/** The passkey button; where the browser cannot use passkeys, a notice in its place. */
function PasskeySignIn() {
    const reboot = useReboot();
    const signIn = useMutation({
        mutationFn: async () => {
            const options = await read(api.POST("/api/auth/passkey/options"));
            const used = await get(options.publicKey as OptionsJson);
            return read(
                api.POST("/api/auth/passkey", {
                    body: { credential: used.credential, prf: used.prf },
                }),
            );
        },
        onSuccess: () => reboot(),
    });
    const refusal = isBrowserRefusal(signIn.error) ? failureOf(signIn.error) : null;

    if (refusal === "failedCert") {
        return (
            <Notice tone="warning" title="Passkeys are off here" live>
                <p>
                    This browser does not trust the site's certificate, so passkeys cannot be used.
                    Sign in with a provider or your password. To unlock your keys, use your
                    passphrase.
                </p>
            </Notice>
        );
    }

    return (
        <div className={styles.stack}>
            <Button
                variant="primary"
                block
                busy={signIn.isPending}
                onClick={() => {
                    signIn.mutate();
                }}
            >
                <KeyRound aria-hidden="true" />
                Sign in with a passkey
            </Button>
            {refusal === "failed" && (
                <Notice tone="danger" title="Not signed in" live>
                    <p>No passkey was used. Try again, or sign in another way.</p>
                </Notice>
            )}
            {signIn.isError && refusal === null && (
                <Notice tone="danger" title="Not signed in" live>
                    <p>
                        {say(signIn.error, {
                            wrongCredentials: "This passkey is not known here.",
                            webauthnFailed: "The passkey's answer did not check out. Try again.",
                            methodOff: "Signing in with a passkey is off.",
                            disabled: "That account is disabled.",
                            limited: "Too many tries. Wait a minute, then try again.",
                        })}
                    </p>
                </Notice>
            )}
        </div>
    );
}

interface PasswordSignInProps {
    /** Other ways come first: a divider goes above. */
    divided: boolean;
    /** The only way to sign in here: its button is the primary one. */
    primary: boolean;
    /** Passwords can be reset by mail: the link shows. */
    reset: boolean;
}

/** The e-mail and password form. */
function PasswordSignIn({ divided, primary, reset }: PasswordSignInProps) {
    const reboot = useReboot();
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [wrong, setWrong] = useState<string | null>(null);
    const signIn = useMutation({
        mutationFn: () =>
            read(api.POST("/api/auth/login", { body: { email: email.trim(), password } })),
        onSuccess: () => reboot(),
    });

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        const found =
            email.trim() === "" || password === "" ? "Fill in your email and password." : null;
        setWrong(found);

        if (found === null) {
            signIn.mutate();
        }
    }

    return (
        <form className={styles.form} onSubmit={submit} noValidate>
            {divided && <div className={styles.divider}>or with your email</div>}
            <TextField
                label="Email"
                type="email"
                autoComplete="username"
                value={email}
                onChange={(event) => {
                    setEmail(event.target.value);
                }}
            />
            <TextField
                label="Password"
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(event) => {
                    setPassword(event.target.value);
                }}
            />
            {reset && (
                <p className={styles.forgot}>
                    <Link to="/forgot-password">Forgot password?</Link>
                </p>
            )}
            {wrong !== null && (
                <Notice tone="danger" live>
                    <p>{wrong}</p>
                </Notice>
            )}
            {wrong === null && signIn.isError && (
                <Notice tone="danger" title="Not signed in" live>
                    <p>
                        {say(signIn.error, {
                            wrongCredentials: "The email or password is wrong.",
                            disabled: "That account is disabled.",
                            methodOff: "Signing in with a password is off.",
                            limited: "Too many tries. Wait a minute, then try again.",
                        })}
                    </p>
                </Notice>
            )}
            <Button
                variant={primary ? "primary" : "secondary"}
                type="submit"
                block
                busy={signIn.isPending}
            >
                Sign in
            </Button>
        </form>
    );
}
