import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type SyntheticEvent } from "react";
import { Navigate, useNavigate } from "react-router";
import { api, read } from "../../api/client";
import { ApiProblem } from "../../api/problem";
import type { ProviderLogo as Logo } from "../../api/values";
import { Button } from "../../components/Button/Button";
import { Notice } from "../../components/Notice/Notice";
import { ProviderButton } from "../../components/ProviderButton/ProviderButton";
import { Spinner } from "../../components/Spinner/Spinner";
import { TextField } from "../../components/TextField/TextField";
import { SESSION_KEY } from "../queries";
import { needsToken, TOKEN_AGAIN } from "../setupSession";
import { useSetupStatus, useStatusAnswer } from "../useSetupStatus";
import { WizardStep } from "../WizardStep";
import styles from "./steps.module.css";

const NEXT = "/setup/registration";
const MIN_PASSWORD = 12;
const MAX_PASSWORD_BYTES = 72;

/** Why a provider sign-in that came back refused was refused, by the backend's reason. */
const REFUSED: Record<string, string> = {
    domain: "Your email address's domain is not among the allowed domains.",
    emailNotVerified:
        "The provider did not confirm your email address, and the allowed domains need it.",
    disabled: "That account is disabled.",
    methodOff: "That sign-in method is off.",
};

/** The local account form as typed. */
interface Account {
    name: string;
    userName: string;
    email: string;
    password: string;
    again: string;
}

const EMPTY: Account = { name: "", userName: "", email: "", password: "", again: "" };

/** The first thing wrong with the form, checked in order, or null. */
function problemOf(a: Account, emailRequired: boolean): string | null {
    const userName = a.userName.trim();
    const email = a.email.trim();

    if (userName === "" || (emailRequired && email === "") || a.password === "" || a.again === "") {
        return emailRequired
            ? "Fill in the user name, email and both passwords."
            : "Fill in the user name and both passwords.";
    }

    if (email !== "" && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) {
        return "That email address does not look right.";
    }

    if (a.password.length < MIN_PASSWORD) {
        return `The password needs at least ${String(MIN_PASSWORD)} characters.`;
    }

    if (new TextEncoder().encode(a.password).length > MAX_PASSWORD_BYTES) {
        return `The password is too long: at most ${String(MAX_PASSWORD_BYTES)} bytes.`;
    }

    if (a.password.toLowerCase().includes(userName.toLowerCase())) {
        return "The password cannot contain the user name.";
    }

    if (a.password !== a.again) {
        return "The passwords do not match.";
    }

    return null;
}

/**
 * What a provider sign-in left in the address when it came back refused or failed (`?signin=`),
 * read once and then taken out of the address.
 */
function useSignInResult(): string | null {
    const [result] = useState(() => {
        const query = new URLSearchParams(window.location.search);
        const signin = query.get("signin");

        if (signin === null) {
            return null;
        }

        const reason = query.get("reason") ?? "";
        return signin === "refused"
            ? (REFUSED[reason] ?? "The sign-in was refused.")
            : "The sign-in did not complete. Try again, or check the provider's settings.";
    });
    useEffect(() => {
        if (result !== null) {
            const url = window.location.pathname + window.location.hash;
            window.history.replaceState(window.history.state, "", url);
        }
    }, [result]);
    return result;
}

/**
 * Step 7: the account that finishes setup. A button per provider, and the local account form when
 * local accounts are on. Continue waits for the account.
 */
export function FirstAccount() {
    const navigate = useNavigate();
    const queryClient = useQueryClient();
    const keepStatus = useStatusAnswer();
    const status = useSetupStatus().data;
    const signInResult = useSignInResult();
    const [account, setAccount] = useState(EMPTY);
    const [wrong, setWrong] = useState<string | null>(null);
    const result = useRef<HTMLDivElement>(null);
    const methods = useQuery({
        queryKey: ["auth", "methods"],
        queryFn: () => read(api.GET("/api/auth/methods")),
    });
    const create = useMutation({
        mutationFn: () =>
            read(
                api.POST("/api/setup/first-account", {
                    body: {
                        userName: account.userName.trim(),
                        password: account.password,
                        name: account.name.trim() === "" ? null : account.name.trim(),
                        email: account.email.trim() === "" ? null : account.email.trim(),
                    },
                }),
            ),
        onSuccess: async (answer) => {
            keepStatus(answer);
            await queryClient.invalidateQueries({ queryKey: SESSION_KEY });
        },
    });
    const state = status?.steps.find((s) => s.id === "firstAccount")?.state ?? "todo";
    const exists = create.error instanceof ApiProblem && create.error.is("alreadyDone");
    // Asked only once an account exists: before, the setup session alone answers 401.
    const session = useQuery({
        queryKey: SESSION_KEY,
        queryFn: () => read(api.GET("/api/session")),
        enabled: state !== "todo" || create.isSuccess || exists,
    });
    const failed = wrong !== null || (create.isError && !exists);
    useEffect(() => {
        if (failed) {
            result.current?.scrollIntoView({ block: "nearest" });
        }
    }, [failed, wrong]);

    if (needsToken(methods.error) || needsToken(create.error)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    const me = session.data ?? null;
    const ready = state !== "todo";
    // Made, but its address waits for the confirmation link.
    const waiting = !ready && me !== null;
    const emailRequired = methods.data?.emailRequired ?? false;
    const providers = (methods.data?.methods ?? []).filter(
        (m) => (m.kind === "oidc" || m.kind === "github") && m.signInUrl !== null,
    );

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        const found = problemOf(account, emailRequired);
        setWrong(found);

        if (found === null) {
            create.mutate();
        }
    }

    function field(name: keyof Account) {
        return {
            value: account[name],
            onChange: (event: { target: { value: string } }) => {
                setAccount({ ...account, [name]: event.target.value });
            },
        };
    }

    return (
        <WizardStep
            title="First account"
            intro="The account that finishes setup and adds the first cluster."
            reason={ready ? undefined : "Create the account or sign in to continue."}
            action={
                <Button
                    variant="primary"
                    disabled={!ready}
                    onClick={() => {
                        void navigate(NEXT);
                    }}
                >
                    Continue
                </Button>
            }
        >
            {methods.isPending && (
                <p className={styles.inline}>
                    <Spinner />
                    Reading the sign-in methods
                </p>
            )}
            {methods.isError && (
                <Notice tone="danger" title="The sign-in methods cannot be read" live>
                    <p>{methods.error.message}</p>
                </Notice>
            )}
            {ready && me !== null && (
                <Notice tone="success" title={`Signed in as ${me.name}`} live>
                    <p>
                        {[me.userName, me.email]
                            .filter((v) => v !== null && v !== undefined)
                            .join(", ")}
                        . You finish setup with this account.
                    </p>
                </Notice>
            )}
            {waiting && (
                <Notice tone="info" title="Confirm your email address" live>
                    <p>
                        We sent a link to {me.pendingEmail ?? me.email ?? "your address"}. Open it
                        to continue.
                    </p>
                </Notice>
            )}
            {!ready && !waiting && methods.isSuccess && (
                <>
                    {signInResult !== null && (
                        <Notice tone="danger" title="Not signed in" live>
                            <p>{signInResult}</p>
                        </Notice>
                    )}
                    {providers.length > 0 && (
                        <div className={styles.providers}>
                            {providers.map((m) => (
                                <ProviderButton
                                    key={m.slug}
                                    href={m.signInUrl ?? ""}
                                    name={m.name}
                                    logo={(m.logo ?? null) as Logo | null}
                                />
                            ))}
                            <p className={`${styles.muted} ${styles.center}`}>
                                Signing in leaves this page and comes back here.
                            </p>
                        </div>
                    )}
                    {methods.data.localSignIn && (
                        <form className={styles.form} onSubmit={submit} noValidate>
                            {providers.length > 0 && (
                                <div className={styles.divider}>or create a local account</div>
                            )}
                            <div className={styles.pair}>
                                <TextField
                                    label="Name (optional)"
                                    autoComplete="name"
                                    placeholder="Your full name"
                                    {...field("name")}
                                />
                                <TextField
                                    label="User name"
                                    autoComplete="username"
                                    placeholder="For example ana.ruiz"
                                    {...field("userName")}
                                />
                            </div>
                            <TextField
                                label={emailRequired ? "Email" : "Email (optional)"}
                                type="email"
                                autoComplete="email"
                                placeholder="you@example.com"
                                {...field("email")}
                            />
                            <div className={styles.pair}>
                                <TextField
                                    label="Password"
                                    type="password"
                                    autoComplete="new-password"
                                    help={`At least ${String(MIN_PASSWORD)} characters.`}
                                    {...field("password")}
                                />
                                <TextField
                                    label="Confirm password"
                                    type="password"
                                    autoComplete="new-password"
                                    {...field("again")}
                                />
                            </div>
                            <div ref={result}>
                                {wrong !== null && (
                                    <Notice tone="danger" live>
                                        <p>{wrong}</p>
                                    </Notice>
                                )}
                                {wrong === null && create.isError && !exists && (
                                    <Notice tone="danger" title="The account was not created" live>
                                        <p>{create.error.message}</p>
                                    </Notice>
                                )}
                            </div>
                            <div>
                                <Button variant="primary" type="submit" busy={create.isPending}>
                                    Create account
                                </Button>
                            </div>
                        </form>
                    )}
                </>
            )}
        </WizardStep>
    );
}
