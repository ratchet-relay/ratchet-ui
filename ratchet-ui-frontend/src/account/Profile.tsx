import { useMutation } from "@tanstack/react-query";
import { useState, type SyntheticEvent } from "react";
import { api, done, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import { PASSWORD_HELP, passwordProblem, looksLikeEmail } from "../auth/password";
import { say } from "../auth/words";
import { Badge } from "../components/Badge/Badge";
import { Button } from "../components/Button/Button";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { Notice } from "../components/Notice/Notice";
import { TextField } from "../components/TextField/TextField";
import { useToast } from "../components/Toast/Toast";
import type { Session } from "../session/boot";
import { useReboot } from "../session/useBoot";
import styles from "./account.module.css";
import { Card } from "../components/Card/Card";

/**
 * The Profile tab: the name, the email address and, for a local account, changing it and the
 * password. The name is shown, not edited: a provider sign-in sets it, and a local account at
 * registration.
 */
export function Profile({ session }: { session: Session }) {
    const local = session.localEmail !== null && session.localEmail !== undefined;
    return (
        <div className={styles.stack}>
            <div className={styles.grid}>
                <Card title="Profile">
                    <KeyValue rows={[["Name", session.name]]} />
                    <p className={styles.muted}>
                        {local
                            ? "Set when your account was made."
                            : "From your sign-in provider, at each sign-in."}
                    </p>
                </Card>
                <Email session={session} local={local} />
            </div>
            {local && <Password />}
        </div>
    );
}

interface EmailProps {
    session: Session;
    /** A local account: the address can change here. */
    local: boolean;
}

/** The address: confirmed or not, one waiting for its link, and the change form. */
function Email({ session, local }: EmailProps) {
    const address = local ? session.localEmail : session.email;
    const confirmed = local
        ? session.emailVerified && session.email === session.localEmail
        : session.emailVerified;
    const pending = session.pendingEmail ?? null;
    return (
        <Card title="Email">
            {address === null || address === undefined ? (
                <p className={styles.muted}>Your sign-in provider gave no address.</p>
            ) : (
                <div className={styles.row}>
                    <span className={styles.text}>{address}</span>
                    {confirmed ? (
                        <Badge tone="success">Confirmed</Badge>
                    ) : (
                        <Badge tone="warning">Not confirmed</Badge>
                    )}
                </div>
            )}
            {pending !== null && <Pending address={pending} />}
            {local ? (
                <ChangeEmail />
            ) : (
                <p className={styles.muted}>Your sign-in provider sets it.</p>
            )}
        </Card>
    );
}

/** The address waiting for its confirmation link, and sending the link again. */
function Pending({ address }: { address: string }) {
    const reboot = useReboot();
    const toast = useToast();
    const resend = useMutation({
        mutationFn: () => read(api.POST("/api/session/email/resend")),
        onSuccess: (answer) => {
            toast.success("Link sent", `A new link went to ${answer.pendingEmail}.`);
        },
        onError: async (error) => {
            if (error instanceof ApiProblem && error.is("nothingToConfirm")) {
                await reboot();
            }
        },
    });
    return (
        <Notice tone="info" title="Waiting for confirmation">
            <p>
                We sent a link to <strong>{address}</strong>. Your current address stays until you
                open it.
            </p>
            {resend.isError && (
                <p role="alert">
                    {say(resend.error, {
                        limited:
                            "Links go out at most once a minute and five a day. Use the latest link, or wait, then try again.",
                        notAvailable: "Mail is off, so no link can be sent. Ask an admin.",
                        nothingToConfirm: "No address waits for its link any more.",
                    })}
                </p>
            )}
            <div>
                <Button
                    small
                    busy={resend.isPending}
                    onClick={() => {
                        resend.mutate();
                    }}
                >
                    Send the link again
                </Button>
            </div>
        </Notice>
    );
}

/** A local account's new address: a link goes to it, and the old one stays until it is used. */
function ChangeEmail() {
    const reboot = useReboot();
    const toast = useToast();
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [wrong, setWrong] = useState<string | null>(null);
    const change = useMutation({
        mutationFn: () =>
            read(
                api.PUT("/api/session/email", {
                    body: { email: email.trim(), currentPassword: password },
                }),
            ),
        onSuccess: async (answer) => {
            setEmail("");
            setPassword("");
            toast.success("Link sent", `Open the link sent to ${answer.pendingEmail} to confirm.`);
            await reboot();
        },
    });

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        const found = !looksLikeEmail(email)
            ? "Fill in the new address."
            : password === ""
              ? "Fill in your current password."
              : null;
        setWrong(found);

        if (found === null) {
            change.mutate();
        }
    }

    return (
        <form className={styles.form} onSubmit={submit} noValidate>
            <TextField
                label="New address"
                type="email"
                autoComplete="email"
                placeholder="name@example.com"
                help="We send a link to the new address. The old one stays until you confirm."
                value={email}
                onChange={(event) => {
                    setEmail(event.target.value);
                }}
            />
            <TextField
                label="Current password"
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(event) => {
                    setPassword(event.target.value);
                }}
            />
            {wrong !== null && (
                <Notice tone="danger" live>
                    <p>{wrong}</p>
                </Notice>
            )}
            {wrong === null && change.isError && (
                <Notice tone="danger" title="No link was sent" live>
                    <p>
                        {say(change.error, {
                            wrongCredentials: "The current password is wrong.",
                            emailTaken: "Another account uses that address.",
                            notAvailable:
                                "Mail is off, so the address cannot change. Ask an admin.",
                            limited:
                                "Too many tries, or five links today already. Wait, then try again.",
                        })}
                    </p>
                </Notice>
            )}
            <div className={styles.row}>
                <Button type="submit" busy={change.isPending}>
                    Send confirmation link
                </Button>
            </div>
        </form>
    );
}

/** A local account's password: the current one, then the new one twice. */
function Password() {
    const toast = useToast();
    const [current, setCurrent] = useState("");
    const [password, setPassword] = useState("");
    const [again, setAgain] = useState("");
    const [wrong, setWrong] = useState<string | null>(null);
    const change = useMutation({
        mutationFn: () =>
            done(
                api.PUT("/api/session/password", {
                    body: { currentPassword: current, newPassword: password },
                }),
            ),
        onSuccess: () => {
            setCurrent("");
            setPassword("");
            setAgain("");
            toast.success("Password changed", "Your other sessions were signed out.");
        },
    });

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        const found =
            current === "" ? "Fill in your current password." : passwordProblem(password, again);
        setWrong(found);

        if (found === null) {
            change.mutate();
        }
    }

    return (
        <Card title="Password">
            <form className={styles.form} onSubmit={submit} noValidate>
                <div className={styles.fields}>
                    <TextField
                        label="Current password"
                        type="password"
                        autoComplete="current-password"
                        value={current}
                        onChange={(event) => {
                            setCurrent(event.target.value);
                        }}
                    />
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
                </div>
                {wrong !== null && (
                    <Notice tone="danger" live>
                        <p>{wrong}</p>
                    </Notice>
                )}
                {wrong === null && change.isError && (
                    <Notice tone="danger" title="The password was not changed" live>
                        <p>
                            {say(change.error, {
                                wrongCredentials: "The current password is wrong.",
                                limited: "Too many tries. Wait a minute, then try again.",
                            })}
                        </p>
                    </Notice>
                )}
                <div className={styles.row}>
                    <Button variant="primary" type="submit" busy={change.isPending}>
                        Change password
                    </Button>
                </div>
            </form>
        </Card>
    );
}
