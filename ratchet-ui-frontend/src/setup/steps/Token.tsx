import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type SyntheticEvent } from "react";
import { useNavigate, useSearchParams } from "react-router";
import { api, done } from "../../api/client";
import { ApiProblem } from "../../api/problem";
import { Button } from "../../components/Button/Button";
import { CodeBlock } from "../../components/CodeBlock/CodeBlock";
import { Notice } from "../../components/Notice/Notice";
import { TextField } from "../../components/TextField/TextField";
import { useReboot } from "../../session/useBoot";
import { WizardStep } from "../WizardStep";
import { SETUP_STATUS_KEY, useSetupStatus } from "../useSetupStatus";
import styles from "./steps.module.css";

/** The line the app prints, its token left out (a placeholder is never a value). */
const LOG_LINE =
    "Setup is not finished. Setup token: ratchet_… (valid until setup finishes or the next restart)";

/** The id of the form, so the footer's Continue submits it. */
const FORM = "setup-token";

/** Step 2: the token from the log opens a setup session in this browser. */
export function Token() {
    const navigate = useNavigate();
    const queryClient = useQueryClient();
    const reboot = useReboot();
    const again = useSearchParams()[0].get("again") !== null;
    const status = useSetupStatus().data;
    const opened = status?.steps.find((s) => s.id === "token")?.state === "done" && !again;
    const [token, setToken] = useState("");
    const open = useMutation({
        mutationFn: (text: string) =>
            done(api.POST("/api/setup/session", { body: { token: text } })),
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: SETUP_STATUS_KEY });
            await navigate("/setup/environment");
        },
        onError: async (error) => {
            // Setup finished elsewhere: boot again, which leaves the wizard.
            if (error instanceof ApiProblem && error.is("state")) {
                await reboot();
            }
        },
    });
    const empty = token.trim() === "";
    const submit = (event: SyntheticEvent) => {
        event.preventDefault();

        if (opened && empty) {
            void navigate("/setup/environment");
            return;
        }

        open.mutate(token);
    };
    const wrong = open.error instanceof ApiProblem && open.error.is("invalid");
    const limited = open.error instanceof ApiProblem && open.error.is("limited");
    const other = open.isError && !wrong && !limited;
    return (
        <WizardStep
            title="Setup token"
            intro="This install has no setup yet. The setup token is in the app's log."
            reason={empty && !opened ? "Paste the token to continue." : undefined}
            action={
                <Button
                    variant="primary"
                    type="submit"
                    form={FORM}
                    disabled={empty && !opened}
                    busy={open.isPending}
                >
                    Continue
                </Button>
            }
        >
            {again && (
                <Notice tone="info" title="Open setup again">
                    <p>
                        This browser's setup session ended: it sat idle for 30 minutes, setup was
                        opened in another browser, or the app restarted. Paste the token from the
                        log: the one printed at the app's last start.
                    </p>
                </Notice>
            )}
            {opened && (
                <Notice tone="success" title="Setup is open">
                    <p>The token was taken. Continue, or paste a new one after a restart.</p>
                </Notice>
            )}
            <div className={styles.group}>
                <span className={styles.label}>The line to look for in the log</span>
                <CodeBlock small>{LOG_LINE}</CodeBlock>
            </div>
            <form id={FORM} onSubmit={submit}>
                <TextField
                    label="Setup token"
                    placeholder="Paste the token from the log"
                    autoComplete="off"
                    spellCheck={false}
                    value={token}
                    onChange={(e) => {
                        setToken(e.target.value);
                        open.reset();
                    }}
                    help={
                        wrong
                            ? undefined
                            : "Case, dashes and spaces do not matter. You can leave out ratchet_."
                    }
                    error={wrong ? "The setup token is wrong. It is in the server log." : undefined}
                />
            </form>
            {limited && (
                <Notice tone="danger" title="Too many tries" live>
                    <p>
                        Five wrong tokens in a minute from this address. Wait a minute, then try
                        again.
                    </p>
                </Notice>
            )}
            {other && (
                <Notice tone="danger" title="The token could not be checked" live>
                    <p>{open.error.message}</p>
                </Notice>
            )}
        </WizardStep>
    );
}
