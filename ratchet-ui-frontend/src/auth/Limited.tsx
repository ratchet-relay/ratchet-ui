import { useMutation } from "@tanstack/react-query";
import { useEffect, useState, type SyntheticEvent } from "react";
import { api, done, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import { Button } from "../components/Button/Button";
import { Notice } from "../components/Notice/Notice";
import { TextField } from "../components/TextField/TextField";
import type { Session } from "../session/boot";
import { useBoot, useReboot } from "../session/useBoot";
import { useSignOut } from "../session/useSignOut";
import styles from "./auth.module.css";
import { PASSWORD_HELP, passwordProblem } from "./password";
import { say } from "./words";

/**
 * The page of a session that must clear one thing first, in the backend's order: confirm its
 * address, change the password an admin set, or wait for an admin's approval.
 */
export function Limited() {
    const boot = useBoot();

    if (boot.kind !== "signedIn") {
        return null;
    }

    const session = boot.session;
    return (
        <div className={styles.page}>
            {session.mustConfirmEmail ? (
                <ConfirmFirst session={session} />
            ) : session.mustChangePassword ? (
                <ChangePassword />
            ) : (
                <WaitForApproval session={session} />
            )}
            <SignOut />
        </div>
    );
}

/**
 * Runs boot again when the tab comes back into view: the link may have been used in another tab, or
 * an admin may have approved the account meanwhile.
 */
function useRebootOnReturn() {
    const reboot = useReboot();
    useEffect(() => {
        function seen() {
            if (document.visibilityState === "visible") {
                void reboot();
            }
        }

        document.addEventListener("visibilitychange", seen);
        return () => {
            document.removeEventListener("visibilitychange", seen);
        };
    }, [reboot]);
}

function ConfirmFirst({ session }: { session: Session }) {
    const reboot = useReboot();
    useRebootOnReturn();
    const resend = useMutation({
        mutationFn: () => read(api.POST("/api/session/email/resend")),
        onError: async (error) => {
            if (error instanceof ApiProblem && error.is("nothingToConfirm")) {
                await reboot();
            }
        },
    });
    const address = session.pendingEmail ?? session.localEmail ?? "your address";
    return (
        <>
            <div className={styles.head}>
                <h1 className={styles.title}>Check your email</h1>
                <p className={styles.text}>
                    We sent a link to <strong>{address}</strong>. Open it to confirm your address.
                    {session.state === "pending" &&
                        " After that, an admin approves your account before you can use it."}
                </p>
            </div>
            {resend.isSuccess && (
                <Notice tone="success" title="Link sent" live>
                    <p>
                        A new link went to {resend.data.pendingEmail}. The one sent before no longer
                        works.
                    </p>
                </Notice>
            )}
            {resend.isError && (
                <Notice tone="danger" title="No link was sent" live>
                    <p>
                        {say(resend.error, {
                            limited:
                                "Links go out at most once a minute and five a day. Use the latest link, or wait, then try again.",
                            notAvailable: "Mail is off, so no link can be sent. Ask an admin.",
                        })}
                    </p>
                </Notice>
            )}
            <div className={styles.actions}>
                <Button
                    busy={resend.isPending}
                    onClick={() => {
                        resend.mutate();
                    }}
                >
                    Send the link again
                </Button>
            </div>
        </>
    );
}

function ChangePassword() {
    const reboot = useReboot();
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
        onSuccess: () => reboot(),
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
        <>
            <div className={styles.head}>
                <h1 className={styles.title}>Change your password</h1>
                <p className={styles.muted}>
                    An admin set a temporary password for your account. Choose your own to continue.
                </p>
            </div>
            <form className={styles.form} onSubmit={submit} noValidate>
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
                <Button variant="primary" type="submit" block busy={change.isPending}>
                    Change password
                </Button>
            </form>
        </>
    );
}

function WaitForApproval({ session }: { session: Session }) {
    useRebootOnReturn();
    return (
        <div className={styles.head}>
            <h1 className={styles.title}>Waiting for approval</h1>
            <p className={styles.muted}>
                Your account {session.localEmail ?? session.email ?? session.name} is registered. An
                admin must approve it before you can use Ratchet UI; try again later.
            </p>
        </div>
    );
}

function SignOut() {
    const { signOut, failed } = useSignOut();
    return (
        <>
            {failed && (
                <Notice tone="danger" live>
                    <p>Sign-out failed. Try again.</p>
                </Notice>
            )}
            <div className={styles.actions}>
                <Button
                    variant="ghost"
                    onClick={() => {
                        void signOut();
                    }}
                >
                    Sign out
                </Button>
            </div>
        </>
    );
}
