import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { Navigate, useNavigate } from "react-router";
import { api, read } from "../../api/client";
import { ApiProblem } from "../../api/problem";
import type { components } from "../../api/schema.gen";
import type { SmtpSecurity } from "../../api/values";
import { Button } from "../../components/Button/Button";
import { Notice } from "../../components/Notice/Notice";
import { SelectField } from "../../components/SelectField/SelectField";
import { Spinner } from "../../components/Spinner/Spinner";
import { TextField } from "../../components/TextField/TextField";
import { useAuthenticationSettings } from "../queries";
import { needsToken, TOKEN_AGAIN } from "../setupSession";
import { SETUP_STATUS_KEY, useSetupStatus } from "../useSetupStatus";
import { WizardStep } from "../WizardStep";
import styles from "./steps.module.css";

type Smtp = components["schemas"]["SmtpResponse"];

const SMTP_KEY = ["setup", "smtp"] as const;
const NEXT = "/setup/first-account";

const SECURITY: readonly (readonly [SmtpSecurity, string])[] = [
    ["starttls", "STARTTLS"],
    ["tls", "TLS"],
    ["none", "None (a relay on this host only)"],
];

/** The SMTP settings as typed. */
interface Settings {
    host: string;
    port: string;
    security: string;
    from: string;
    userName: string;
    password: string;
    testTo: string;
}

function initial(smtp: Smtp): Settings {
    return {
        host: smtp.host ?? "",
        port: smtp.port === null || smtp.port === undefined ? "" : String(smtp.port),
        security: smtp.security ?? "starttls",
        from: smtp.from ?? "",
        userName: smtp.userName ?? "",
        password: "",
        testTo: smtp.pendingTo ?? "",
    };
}

/** The body that tries the settings: an empty password keeps the stored one. */
function body(s: Settings, passwordSet: boolean) {
    const port = Number.parseInt(s.port, 10);
    const userName = s.userName.trim();
    return {
        enabled: true,
        host: s.host.trim(),
        port: Number.isNaN(port) ? null : port,
        security: s.security,
        from: s.from.trim(),
        userName: userName === "" ? null : userName,
        password: s.password === "" && passwordSet && userName !== "" ? null : s.password,
        testTo: s.testTo.trim(),
    };
}

/** The server's reply in a refused send, when it gave one. */
function smtpReply(error: Error): string | null {
    return error instanceof ApiProblem ? (error.body.smtpReply ?? null) : null;
}

/**
 * Step 6: the mail server. Required while local accounts are on; with providers only, Skip turns
 * mail off. The settings count once the code they mailed comes back.
 */
export function Email() {
    const smtp = useQuery({
        queryKey: SMTP_KEY,
        queryFn: () => read(api.GET("/api/setup/smtp")),
    });
    const settings = useAuthenticationSettings();

    if (needsToken(smtp.error) || needsToken(settings.error)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    if (smtp.isSuccess && settings.isSuccess) {
        return <EmailForm smtp={smtp.data} localAccounts={settings.data.localAccounts} />;
    }

    return (
        <WizardStep
            title="Email"
            intro="The mail server the UI sends from."
            action={
                <Button variant="primary" disabled>
                    Continue
                </Button>
            }
        >
            {smtp.isError || settings.isError ? (
                <Notice tone="danger" title="The mail settings cannot be read" live>
                    <p>{(smtp.error ?? settings.error)?.message}</p>
                </Notice>
            ) : (
                <p className={styles.inline}>
                    <Spinner />
                    Reading the mail settings
                </p>
            )}
        </WizardStep>
    );
}

interface EmailFormProps {
    smtp: Smtp;
    localAccounts: boolean;
}

function EmailForm({ smtp, localAccounts }: EmailFormProps) {
    const navigate = useNavigate();
    const queryClient = useQueryClient();
    const status = useSetupStatus().data;
    const [values, setValues] = useState(() => initial(smtp));
    const [code, setCode] = useState("");
    const sendResult = useRef<HTMLDivElement>(null);
    const codeResult = useRef<HTMLDivElement>(null);
    const send = useMutation({
        mutationFn: () =>
            read(api.PUT("/api/setup/smtp", { body: body(values, smtp.passwordSet) })),
        onSuccess: (answer) => {
            queryClient.setQueryData(SMTP_KEY, answer);
        },
    });
    const confirm = useMutation({
        mutationFn: () =>
            read(api.POST("/api/setup/smtp/confirm", { body: { code: code.trim() } })),
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: SETUP_STATUS_KEY });
        },
    });
    const skip = useMutation({
        mutationFn: () => read(api.PUT("/api/setup/smtp", { body: { enabled: false } })),
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: SETUP_STATUS_KEY });
            await navigate(NEXT);
        },
    });
    const sent = send.isSuccess || send.isError;
    const confirmed = confirm.isSuccess || confirm.isError;
    useEffect(() => {
        if (sent) {
            sendResult.current?.scrollIntoView({ block: "nearest" });
        }
    }, [sent]);
    useEffect(() => {
        if (confirmed) {
            codeResult.current?.scrollIntoView({ block: "nearest" });
        }
    }, [confirmed]);

    if ([send.error, confirm.error, skip.error].some(needsToken)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    /** A field's props: editing it resets a check already made. */
    function field(name: keyof Settings) {
        return {
            value: values[name],
            onChange: (event: { target: { value: string } }) => {
                setValues({ ...values, [name]: event.target.value });
                send.reset();
                confirm.reset();
                setCode("");
            },
        };
    }

    const state = status?.steps.find((s) => s.id === "smtp")?.state ?? "todo";
    const ready = state !== "todo" || confirm.isSuccess;
    const filled = values.host.trim() !== "" && values.from.trim() !== "" && values.testTo !== "";
    const reply = send.error === null ? null : smtpReply(send.error);
    return (
        <WizardStep
            title="Email"
            intro="The mail server the UI sends from."
            reason={ready ? undefined : "Confirm the code to continue."}
            action={
                <div className={styles.inline}>
                    {!localAccounts && !smtp.preset && (
                        <Button
                            variant="ghost"
                            busy={skip.isPending}
                            onClick={() => {
                                skip.mutate();
                            }}
                        >
                            Skip
                        </Button>
                    )}
                    <Button
                        variant="primary"
                        disabled={!ready}
                        onClick={() => {
                            void navigate(NEXT);
                        }}
                    >
                        Continue
                    </Button>
                </div>
            }
        >
            <p className={styles.text}>
                {localAccounts
                    ? "Required: local accounts are on, and they need email for address confirmation and password reset."
                    : "Optional: everyone signs in with a provider. Skip turns email off; turning local accounts on later needs it back."}
            </p>
            {smtp.preset ? (
                <Notice tone="info" title="Set by the config">
                    <p>The mail settings come from the config file; nothing to enter here.</p>
                </Notice>
            ) : (
                <>
                    {state === "done" && smtp.enabled === true && !send.isSuccess && (
                        <Notice tone="success" title="Email works">
                            <p>These settings are saved. Change one to check it again.</p>
                        </Notice>
                    )}
                    <div className={styles.pair}>
                        <TextField label="Host" placeholder="smtp.example.com" {...field("host")} />
                        <TextField
                            label="Port"
                            inputMode="numeric"
                            placeholder="The security's usual port"
                            {...field("port")}
                        />
                    </div>
                    <div className={styles.pair}>
                        <SelectField label="Security" options={SECURITY} {...field("security")} />
                        <TextField
                            label="From"
                            placeholder="Ratchet UI <ratchet@example.com>"
                            {...field("from")}
                        />
                    </div>
                    <div className={styles.pair}>
                        <TextField
                            label="User name"
                            autoComplete="off"
                            placeholder="Empty if the server takes no sign-in"
                            {...field("userName")}
                        />
                        <TextField
                            label="Password"
                            type="password"
                            autoComplete="new-password"
                            placeholder={smtp.passwordSet ? "Unchanged" : undefined}
                            {...field("password")}
                        />
                    </div>
                    <TextField
                        label="Send the test code to"
                        type="email"
                        placeholder="you@example.com"
                        help="Your own address. A code goes there to prove these settings work."
                        {...field("testTo")}
                    />
                    <div>
                        <Button
                            disabled={!filled}
                            busy={send.isPending}
                            onClick={() => {
                                confirm.reset();
                                send.mutate();
                            }}
                        >
                            Save and send code
                        </Button>
                    </div>
                    <div ref={sendResult} className={styles.section}>
                        {send.isSuccess && (
                            <>
                                <Notice tone="success" title="Code sent" live>
                                    <p>
                                        We sent a code to {send.data.pendingTo ?? values.testTo}{" "}
                                        with these settings. Type it here to finish this step.
                                    </p>
                                </Notice>
                                <form
                                    className={styles.form}
                                    onSubmit={(event) => {
                                        event.preventDefault();
                                        confirm.mutate();
                                    }}
                                >
                                    <TextField
                                        label="Code"
                                        inputMode="numeric"
                                        autoComplete="one-time-code"
                                        placeholder="The code from the email"
                                        value={code}
                                        onChange={(event) => {
                                            setCode(event.target.value);
                                            confirm.reset();
                                        }}
                                    />
                                    <div>
                                        <Button
                                            variant="primary"
                                            type="submit"
                                            disabled={code.trim() === ""}
                                            busy={confirm.isPending}
                                        >
                                            Confirm code
                                        </Button>
                                    </div>
                                </form>
                            </>
                        )}
                        {send.isError && (
                            <Notice tone="danger" title="Could not send" live>
                                <p>
                                    {reply === null
                                        ? send.error.message
                                        : `The server answered: ${reply}`}
                                </p>
                            </Notice>
                        )}
                    </div>
                    <div ref={codeResult}>
                        {confirm.isSuccess && (
                            <Notice tone="success" title="Email works" live>
                                <p>The code matched. These settings are saved.</p>
                            </Notice>
                        )}
                        {confirm.isError && (
                            <Notice tone="danger" title="Not confirmed" live>
                                <p>
                                    {confirm.error instanceof ApiProblem &&
                                    confirm.error.is("codeWrong")
                                        ? "That code does not match. Check the latest email, or send a new code."
                                        : confirm.error.message}
                                </p>
                            </Notice>
                        )}
                    </div>
                </>
            )}
            {skip.isError && (
                <Notice tone="danger" title="Email was not turned off" live>
                    <p>{skip.error.message}</p>
                </Notice>
            )}
        </WizardStep>
    );
}
