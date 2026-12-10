import { useMutation } from "@tanstack/react-query";
import { useState, type SyntheticEvent } from "react";
import { Link } from "react-router";
import { api, read } from "../api/client";
import { Button } from "../components/Button/Button";
import { Notice } from "../components/Notice/Notice";
import { TextField } from "../components/TextField/TextField";
import { useReboot } from "../session/useBoot";
import styles from "./auth.module.css";
import { type Methods, WithMethods } from "./Methods";
import { looksLikeEmail, PASSWORD_HELP, passwordProblem } from "./password";
import { say } from "./words";

/**
 * Registration of a local account. It signs the new account in; the app then shows what waits
 * (the confirmation link, an admin's approval) on the limited page.
 */
export function Register() {
    return (
        <div className={styles.page}>
            <h1 className={styles.title}>Create an account</h1>
            <WithMethods>{(methods) => <RegisterWith methods={methods} />}</WithMethods>
        </div>
    );
}

/** The form as typed. */
interface Account {
    name: string;
    email: string;
    password: string;
    again: string;
}

const EMPTY: Account = { name: "", email: "", password: "", again: "" };

/** The first thing wrong with the form, checked in order, or null. */
function problemOf(a: Account): string | null {
    if (a.email.trim() === "" || a.password === "" || a.again === "") {
        return "Fill in your email and both passwords.";
    }

    if (!looksLikeEmail(a.email)) {
        return "That email address does not look right.";
    }

    return passwordProblem(a.password, a.again);
}

function RegisterWith({ methods }: { methods: Methods }) {
    const reboot = useReboot();
    const [account, setAccount] = useState(EMPTY);
    const [wrong, setWrong] = useState<string | null>(null);
    const register = useMutation({
        mutationFn: () =>
            read(
                api.POST("/api/auth/register", {
                    body: {
                        email: account.email.trim(),
                        password: account.password,
                        name: account.name.trim() === "" ? null : account.name.trim(),
                    },
                }),
            ),
        onSuccess: () => reboot(),
    });
    const approval = methods.registration === "approval";

    if (!methods.localRegistration) {
        return (
            <>
                <Notice tone="info" title="Registration is closed">
                    <p>New accounts cannot be created here. Ask an admin for access.</p>
                </Notice>
                <p className={styles.muted}>
                    <Link to="/sign-in">Back to sign-in</Link>
                </p>
            </>
        );
    }

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        const found = problemOf(account);
        setWrong(found);

        if (found === null) {
            register.mutate();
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
        <>
            <form className={styles.form} onSubmit={submit} noValidate>
                <TextField label="Name (optional)" autoComplete="name" {...field("name")} />
                <TextField
                    label="Email"
                    type="email"
                    autoComplete="username"
                    help="You sign in with it."
                    {...field("email")}
                />
                <TextField
                    label="Password"
                    type="password"
                    autoComplete="new-password"
                    help={PASSWORD_HELP}
                    {...field("password")}
                />
                <TextField
                    label="Confirm password"
                    type="password"
                    autoComplete="new-password"
                    {...field("again")}
                />
                {wrong !== null && (
                    <Notice tone="danger" live>
                        <p>{wrong}</p>
                    </Notice>
                )}
                {wrong === null && register.isError && (
                    <Notice tone="danger" title="The account was not created" live>
                        <p>
                            {say(register.error, {
                                emailTaken:
                                    "An account already uses that address. Sign in, or reset its password.",
                                methodOff: "Registration is off.",
                            })}
                        </p>
                    </Notice>
                )}
                <Button variant="primary" type="submit" block busy={register.isPending}>
                    Create account
                </Button>
            </form>
            <p className={styles.muted}>
                Already have one? <Link to="/sign-in">Sign in</Link>.
                {approval && " An admin approves new accounts."}
            </p>
        </>
    );
}
