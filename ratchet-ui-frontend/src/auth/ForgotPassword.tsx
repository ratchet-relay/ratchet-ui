import { useMutation } from "@tanstack/react-query";
import { useState, type SyntheticEvent } from "react";
import { Link } from "react-router";
import { api, done } from "../api/client";
import { Button } from "../components/Button/Button";
import { Notice } from "../components/Notice/Notice";
import { TextField } from "../components/TextField/TextField";
import styles from "./auth.module.css";
import { type Methods, WithMethods } from "./Methods";
import { looksLikeEmail } from "./password";
import { say } from "./words";

/** Asks for a password reset link by mail. The answer is the same whether the address is known. */
export function ForgotPassword() {
    return (
        <div className={styles.page}>
            <h1 className={styles.title}>Reset your password</h1>
            <WithMethods>{(methods) => <ForgotWith methods={methods} />}</WithMethods>
            <p className={styles.muted}>
                <Link to="/sign-in">Back to sign-in</Link>
            </p>
        </div>
    );
}

function ForgotWith({ methods }: { methods: Methods }) {
    const [email, setEmail] = useState("");
    const [wrong, setWrong] = useState<string | null>(null);
    const ask = useMutation({
        mutationFn: () =>
            done(api.POST("/api/auth/password-reset", { body: { email: email.trim() } })),
    });
    const providers = methods.methods
        .filter((m) => m.kind === "oidc" || m.kind === "github")
        .map((m) => m.name);

    if (!methods.passwordReset) {
        return (
            <Notice tone="info" title="Reset by mail is off">
                <p>Ask an admin to set a new password for your account.</p>
            </Notice>
        );
    }

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        const found = looksLikeEmail(email) ? null : "Fill in the email address you sign in with.";
        setWrong(found);

        if (found === null) {
            ask.mutate();
        }
    }

    return (
        <>
            <p className={styles.muted}>
                For accounts that sign in with an email and password.
                {providers.length > 0 &&
                    ` If you sign in with ${providers.join(" or ")}, reset it there.`}
            </p>
            <form className={styles.form} onSubmit={submit} noValidate>
                <TextField
                    label="Email"
                    type="email"
                    autoComplete="username"
                    value={email}
                    onChange={(event) => {
                        setEmail(event.target.value);
                    }}
                />
                <Button variant="primary" type="submit" block busy={ask.isPending}>
                    Send reset link
                </Button>
            </form>
            {wrong !== null && (
                <Notice tone="danger" live>
                    <p>{wrong}</p>
                </Notice>
            )}
            {wrong === null && ask.isSuccess && (
                <Notice tone="success" title="Link sent" live>
                    <p>
                        If an account uses that address, a link is on its way. It works for 30
                        minutes.
                    </p>
                </Notice>
            )}
            {wrong === null && ask.isError && (
                <Notice tone="danger" title="No link was sent" live>
                    <p>
                        {say(ask.error, {
                            notAvailable: "Mail is off, so no link can be sent. Ask an admin.",
                            limited: "Too many requests. Wait a minute, then try again.",
                        })}
                    </p>
                </Notice>
            )}
        </>
    );
}
