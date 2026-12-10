import { useMutation } from "@tanstack/react-query";
import { Link } from "react-router";
import { api, done } from "../api/client";
import { ApiProblem } from "../api/problem";
import { Button } from "../components/Button/Button";
import { Notice } from "../components/Notice/Notice";
import { useBoot, useReboot } from "../session/useBoot";
import styles from "./auth.module.css";
import { useLinkToken } from "./useLinkToken";
import { say } from "./words";

/**
 * A confirmation link's page. The address is confirmed only on the button, not on opening the link:
 * a mail scanner that opens links confirms nothing.
 */
export function ConfirmEmail() {
    const token = useLinkToken();
    return (
        <div className={styles.page}>
            <h1 className={styles.title}>Confirm your email</h1>
            {token === null ? (
                <Notice tone="danger" title="This link is incomplete">
                    <p>Open the link from the mail again.</p>
                </Notice>
            ) : (
                <ConfirmForm token={token} />
            )}
        </div>
    );
}

function ConfirmForm({ token }: { token: string }) {
    const boot = useBoot();
    const reboot = useReboot();
    const confirm = useMutation({
        mutationFn: () => done(api.POST("/api/auth/email/confirm", { body: { token } })),
        onSuccess: () => reboot(),
    });
    const expired = confirm.error instanceof ApiProblem && confirm.error.is("tokenInvalid");
    const onward =
        boot.kind === "signedIn" ? (
            <Link to="/">Continue</Link>
        ) : (
            <Link to="/sign-in">Sign in</Link>
        );

    if (confirm.isSuccess) {
        return (
            <>
                <Notice tone="success" title="Address confirmed" live>
                    <p>Your account uses this address from now on.</p>
                </Notice>
                <p className={styles.text}>{onward}</p>
            </>
        );
    }

    if (expired) {
        return (
            <>
                <Notice tone="danger" title="This link has expired" live>
                    <p>
                        It was used already, a newer one replaced it, or it is older than 24 hours.
                        Sign in to send a new one.
                    </p>
                </Notice>
                <p className={styles.text}>{onward}</p>
            </>
        );
    }

    return (
        <>
            <p className={styles.text}>
                Confirm the address this link was sent to as the address of your account.
            </p>
            <Button
                variant="primary"
                block
                busy={confirm.isPending}
                onClick={() => {
                    confirm.mutate();
                }}
            >
                Confirm address
            </Button>
            {confirm.isError && (
                <Notice tone="danger" title="The address was not confirmed" live>
                    <p>
                        {say(confirm.error, {
                            emailTaken: "Another account confirmed this address first.",
                            limited: "Too many tries. Wait a minute, then try again.",
                        })}
                    </p>
                </Notice>
            )}
        </>
    );
}
