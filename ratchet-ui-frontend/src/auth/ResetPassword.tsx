import { useMutation } from "@tanstack/react-query";
import { useState, type SyntheticEvent } from "react";
import { Link } from "react-router";
import { api, done } from "../api/client";
import { ApiProblem } from "../api/problem";
import { Button } from "../components/Button/Button";
import { Notice } from "../components/Notice/Notice";
import { TextField } from "../components/TextField/TextField";
import { useReboot } from "../session/useBoot";
import styles from "./auth.module.css";
import { PASSWORD_HELP, passwordProblem } from "./password";
import { useLinkToken } from "./useLinkToken";
import { say } from "./words";

/** A reset link's page: a new password, which ends every session of the account. */
export function ResetPassword() {
    const token = useLinkToken();
    return (
        <div className={styles.page}>
            <h1 className={styles.title}>Choose a new password</h1>
            {token === null ? <Incomplete /> : <ResetForm token={token} />}
        </div>
    );
}

function Incomplete() {
    return (
        <Notice tone="danger" title="This link is incomplete">
            <p>
                Open the link from the mail again, or{" "}
                <Link to="/forgot-password">ask for a new one</Link>.
            </p>
        </Notice>
    );
}

function ResetForm({ token }: { token: string }) {
    const reboot = useReboot();
    const [password, setPassword] = useState("");
    const [again, setAgain] = useState("");
    const [wrong, setWrong] = useState<string | null>(null);
    const reset = useMutation({
        mutationFn: () =>
            done(
                api.POST("/api/auth/password-reset/confirm", {
                    body: { token, newPassword: password },
                }),
            ),
        // Every session of the account ended, this browser's too if it had one.
        onSuccess: () => reboot(),
    });
    const expired = reset.error instanceof ApiProblem && reset.error.is("tokenInvalid");

    if (reset.isSuccess) {
        return (
            <>
                <Notice tone="success" title="Password set" live>
                    <p>Sign in with your new password. Every other session was signed out.</p>
                </Notice>
                <Link to="/sign-in">Sign in</Link>
            </>
        );
    }

    if (expired) {
        return (
            <Notice tone="danger" title="This link has expired" live>
                <p>
                    It was used already, or is older than 30 minutes.{" "}
                    <Link to="/forgot-password">Ask for a new one</Link>.
                </p>
            </Notice>
        );
    }

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        const found = passwordProblem(password, again);
        setWrong(found);

        if (found === null) {
            reset.mutate();
        }
    }

    return (
        <form className={styles.form} onSubmit={submit} noValidate>
            <TextField
                label="New password"
                type="password"
                autoComplete="new-password"
                help={PASSWORD_HELP}
                value={password}
                onChange={(event) => {
                    setPassword(event.target.value);
                }}
            />
            <TextField
                label="Confirm new password"
                type="password"
                autoComplete="new-password"
                value={again}
                onChange={(event) => {
                    setAgain(event.target.value);
                }}
            />
            {wrong !== null && (
                <Notice tone="danger" live>
                    <p>{wrong}</p>
                </Notice>
            )}
            {wrong === null && reset.isError && (
                <Notice tone="danger" title="The password was not set" live>
                    <p>
                        {say(reset.error, {
                            limited: "Too many tries. Wait a minute, then try again.",
                        })}
                    </p>
                </Notice>
            )}
            <Button variant="primary" type="submit" block busy={reset.isPending}>
                Set password
            </Button>
            <p className={styles.muted}>Setting it signs you out everywhere.</p>
        </form>
    );
}
