import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Plus } from "lucide-react";
import { useState } from "react";
import { Navigate, useNavigate } from "react-router";
import { api, read } from "../../api/client";
import type { components } from "../../api/schema.gen";
import { Button } from "../../components/Button/Button";
import { ChipsInput } from "../../components/ChipsInput/ChipsInput";
import { Notice } from "../../components/Notice/Notice";
import { Spinner } from "../../components/Spinner/Spinner";
import { Switch } from "../../components/Switch/Switch";
import { PasskeyWarning } from "../PasskeyWarning";
import {
    AUTHENTICATION_KEY,
    METHODS_KEY,
    useAuthenticationSettings,
    useLoginMethods,
} from "../queries";
import { needsToken, TOKEN_AGAIN } from "../setupSession";
import { SETUP_STATUS_KEY } from "../useSetupStatus";
import { WizardStep } from "../WizardStep";
import { AddProvider } from "./AddProvider";
import { ProviderCard } from "./ProviderCard";
import styles from "./steps.module.css";

type LoginMethod = components["schemas"]["LoginMethodResponse"];

/** The login methods turned on and off by a switch: their kind is also their slug. */
type SwitchedKind = "local" | "passkey";

/** An allowed domain as typed: lower case, a leading `@` dropped. */
function domain(entry: string): string {
    return entry.toLowerCase().replace(/^@/, "");
}

/** Turns a switched method on (adding it the first time) or off. */
function setSwitched(
    kind: SwitchedKind,
    on: boolean,
    stored: LoginMethod | undefined,
): Promise<LoginMethod> {
    if (stored === undefined) {
        return read(api.POST("/api/setup/login-methods", { body: { kind } }));
    }

    const params = { path: { slug: kind } };
    return read(api.PUT("/api/setup/login-methods/{slug}", { params, body: { enabled: on } }));
}

/**
 * Step 5: how people sign in. Providers (OIDC or GitHub), local accounts and passkey sign-in (each
 * off until switched on) and the allowed email domains. Nothing is on until the installer chooses.
 */
export function Authentication() {
    const navigate = useNavigate();
    const queryClient = useQueryClient();
    const [adding, setAdding] = useState(false);
    const methods = useLoginMethods();
    const settings = useAuthenticationSettings();

    async function changed() {
        await Promise.all([
            queryClient.invalidateQueries({ queryKey: METHODS_KEY }),
            queryClient.invalidateQueries({ queryKey: AUTHENTICATION_KEY }),
            queryClient.invalidateQueries({ queryKey: SETUP_STATUS_KEY }),
        ]);
    }

    const localOn = methods.data?.some((m) => m.slug === "local" && m.enabled) === true;
    const domains = useMutation({
        mutationFn: (allowedDomains: string[]) =>
            read(api.PUT("/api/setup/authentication", { body: { allowedDomains } })),
        onSuccess: (answer) => {
            queryClient.setQueryData(AUTHENTICATION_KEY, answer);
        },
    });
    const errors = [methods.error, settings.error, domains.error];

    if (errors.some(needsToken)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    const providers = (methods.data ?? []).filter((m) => m.kind === "oidc" || m.kind === "github");
    const ready = localOn || providers.some((m) => m.enabled);
    return (
        <WizardStep
            title="Authentication"
            intro="Choose how people sign in: a provider, local accounts, or both. Nothing is on until you choose."
            reason={
                ready || !methods.isSuccess
                    ? undefined
                    : "Add a provider or turn on local accounts."
            }
            action={
                <Button
                    variant="primary"
                    disabled={!ready}
                    onClick={() => {
                        void navigate("/setup/email");
                    }}
                >
                    Continue
                </Button>
            }
        >
            {(methods.isPending || settings.isPending) && (
                <p className={styles.inline}>
                    <Spinner />
                    Reading the sign-in settings
                </p>
            )}
            {(methods.isError || settings.isError) && (
                <Notice tone="danger" title="The sign-in settings cannot be read" live>
                    <p>{(methods.error ?? settings.error)?.message}</p>
                </Notice>
            )}
            {methods.isSuccess && (
                <section className={styles.section} aria-labelledby="providers-title">
                    <div className={styles.sectionHead}>
                        <h2 className={styles.sectionTitle} id="providers-title">
                            Providers
                        </h2>
                        {providers.length > 0 && (
                            <Button
                                small
                                onClick={() => {
                                    setAdding(true);
                                }}
                            >
                                <Plus aria-hidden="true" />
                                Add provider
                            </Button>
                        )}
                    </div>
                    {providers.length === 0 ? (
                        <div className={styles.empty}>
                            <span className={styles.emptyTitle}>No providers yet</span>
                            <span>
                                Add an OIDC provider (Google is one) or GitHub. Or use local
                                accounts only.
                            </span>
                            <Button
                                variant="primary"
                                small
                                onClick={() => {
                                    setAdding(true);
                                }}
                            >
                                <Plus aria-hidden="true" />
                                Add provider
                            </Button>
                        </div>
                    ) : (
                        providers.map((method) => (
                            <ProviderCard
                                key={method.slug}
                                method={method}
                                onRemoved={() => {
                                    void changed();
                                }}
                            />
                        ))
                    )}
                </section>
            )}
            {methods.isSuccess && (
                <MethodSwitch
                    kind="local"
                    label="Local accounts"
                    description="Email and password in this UI. Keep on so a local admin can still sign in when a provider is down."
                    stored={methods.data.find((m) => m.slug === "local")}
                    onChanged={changed}
                />
            )}
            {methods.isSuccess && (
                <MethodSwitch
                    kind="passkey"
                    label="Passkey sign-in"
                    description="A passkey signs in and unlocks the keys in one step. Each user adds theirs."
                    stored={methods.data.find((m) => m.slug === "passkey")}
                    onChanged={changed}
                />
            )}
            <PasskeyWarning />
            {settings.isSuccess && (
                <ChipsInput
                    label="Allowed email domains"
                    values={settings.data.allowedDomains}
                    placeholder="Add a domain, then press Enter"
                    help="Applies to sign-ins by their verified address. Empty allows every domain."
                    normalize={domain}
                    onChange={(values) => {
                        domains.mutate(values);
                    }}
                />
            )}
            {domains.isError && (
                <Notice tone="danger" title="The domains did not change" live>
                    <p>{domains.error.message}</p>
                </Notice>
            )}
            <AddProvider
                open={adding}
                onOpenChange={setAdding}
                onAdded={() => {
                    void changed();
                }}
            />
        </WizardStep>
    );
}

interface MethodSwitchProps {
    kind: SwitchedKind;
    label: string;
    /** What turning it on means; a preset says the config sets it instead. */
    description: string;
    /** The stored method; none until first switched on. */
    stored: LoginMethod | undefined;
    onChanged: () => Promise<void>;
}

/** A login method switched on and off: local accounts, passkey sign-in. */
function MethodSwitch({ kind, label, description, stored, onChanged }: MethodSwitchProps) {
    const toggle = useMutation({
        mutationFn: (on: boolean) => setSwitched(kind, on, stored),
        onSettled: onChanged,
    });
    const preset = stored?.preset === true;

    if (needsToken(toggle.error)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    return (
        <div className={styles.box}>
            <Switch
                label={label}
                description={preset ? "Set by the config." : description}
                checked={stored?.enabled === true}
                disabled={toggle.isPending || preset}
                onCheckedChange={(on) => {
                    toggle.mutate(on);
                }}
            />
            {toggle.isError && (
                <Notice tone="danger" title={`${label} did not change`} live>
                    <p>{toggle.error.message}</p>
                </Notice>
            )}
        </div>
    );
}
