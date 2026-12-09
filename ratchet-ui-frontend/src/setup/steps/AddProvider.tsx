import { useMutation } from "@tanstack/react-query";
import { KeyRound } from "lucide-react";
import { useState, type SyntheticEvent } from "react";
import { api, read } from "../../api/client";
import type { components } from "../../api/schema.gen";
import { Button } from "../../components/Button/Button";
import { CodeBlock, CodeSlot } from "../../components/CodeBlock/CodeBlock";
import { ChoiceCards, type Choice } from "../../components/ChoiceCards/ChoiceCards";
import { Dialog } from "../../components/Dialog/Dialog";
import { ExternalLink } from "../../components/ExternalLink/ExternalLink";
import { Notice } from "../../components/Notice/Notice";
import { ProviderLogo } from "../../components/ProviderLogo/ProviderLogo";
import { TextField } from "../../components/TextField/TextField";
import { useEnvironment } from "../useEnvironment";
import styles from "./steps.module.css";

type LoginMethod = components["schemas"]["LoginMethodResponse"];

const KINDS: readonly Choice[] = [
    {
        value: "oidc",
        title: "OIDC provider",
        detail: "Google, Okta, Entra ID, Keycloak and others",
        icon: <KeyRound aria-hidden="true" />,
    },
    {
        value: "github",
        title: "GitHub",
        detail: "GitHub accounts",
        icon: <ProviderLogo logo="github" />,
    },
];

const FORM = "add-provider";

/** The providers' own guides to making the client this dialog asks for: name, then links. */
const OIDC_GUIDES: readonly (readonly [string, readonly (readonly [string, string])[]])[] = [
    [
        "Google",
        [
            ["Create the OAuth client", "https://support.google.com/cloud/answer/15549257"],
            ["Keep it to your organization", "https://support.google.com/cloud/answer/15549945"],
        ],
    ],
    [
        "Microsoft Entra ID",
        [
            [
                "Register the app",
                "https://learn.microsoft.com/en-us/entra/identity-platform/quickstart-register-app",
            ],
            [
                "Add a client secret",
                "https://learn.microsoft.com/en-us/entra/identity-platform/how-to-add-credentials",
            ],
            [
                "Add the email and xms_edov ID token claims",
                "https://learn.microsoft.com/en-us/entra/identity-platform/optional-claims",
            ],
        ],
    ],
    [
        "Okta",
        [
            [
                "Create an OIDC app integration",
                "https://help.okta.com/en-us/content/topics/apps/apps_app_integration_wizard_oidc.htm",
            ],
        ],
    ],
    [
        "Keycloak",
        [
            [
                "Create an OIDC client",
                "https://www.keycloak.org/docs/latest/server_admin/#_oidc_clients",
            ],
        ],
    ],
];

const GITHUB_GUIDE =
    "https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/creating-an-oauth-app";

/**
 * The slug the backend makes from a method's name (`LoginMethod.slugFrom`): lower case, each run
 * of other characters one dash, at most 40 characters. GitHub's is always `github`.
 */
function slugOf(kind: string, name: string): string {
    if (kind === "github") {
        return "github";
    }

    const slug = name
        .toLowerCase()
        .replace(/[^a-z0-9]+/g, "-")
        .replace(/^-+|-+$/g, "");
    return slug.length > 40 ? slug.slice(0, 40).replace(/-+$/, "") : slug;
}

/** The providers' guides for the picked kind. */
function Guides({ kind }: { kind: string }) {
    if (kind === "github") {
        return (
            <p className={styles.text}>
                Make an OAuth app at GitHub first:{" "}
                <ExternalLink href={GITHUB_GUIDE}>Creating an OAuth app</ExternalLink>. Its
                authorization callback URL is the redirect URI below.
            </p>
        );
    }

    return (
        <div className={styles.group}>
            <p className={styles.text}>
                Make a web application client at your provider first. Its guides:
            </p>
            <ul className={styles.guides}>
                {OIDC_GUIDES.map(([provider, links]) => (
                    <li key={provider}>
                        <span className={styles.label}>{provider}:</span>{" "}
                        {links.map(([text, href], index) => (
                            <span key={href}>
                                {index > 0 && ", "}
                                <ExternalLink href={href}>{text}</ExternalLink>
                            </span>
                        ))}
                    </li>
                ))}
            </ul>
        </div>
    );
}

interface AddProviderProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    /** After the backend added it. */
    onAdded: (method: LoginMethod) => void;
}

/** The dialog that adds an OIDC provider or GitHub: pick the kind, then its settings. */
export function AddProvider({ open, onOpenChange, onAdded }: AddProviderProps) {
    const [kind, setKind] = useState<string | null>(null);
    const [name, setName] = useState("");
    const [issuer, setIssuer] = useState("");
    const [clientId, setClientId] = useState("");
    const [secret, setSecret] = useState("");
    const publicUrl = useEnvironment().data?.publicUrl ?? null;
    const add = useMutation({
        mutationFn: () => {
            const body = {
                kind,
                name: name.trim() === "" ? null : name.trim(),
                issuer: kind === "oidc" ? issuer.trim() : null,
                clientId: clientId.trim(),
                clientSecret: secret,
            };
            return read(api.POST("/api/setup/login-methods", { body }));
        },
        onSuccess: (method) => {
            onAdded(method);
            close(false);
        },
    });

    function close(next: boolean) {
        if (!next) {
            setKind(null);
            setName("");
            setIssuer("");
            setClientId("");
            setSecret("");
            add.reset();
        }

        onOpenChange(next);
    }

    function submit(event: SyntheticEvent) {
        event.preventDefault();
        add.mutate();
    }

    const slug = kind === null ? "" : slugOf(kind, name);
    const redirectBase =
        publicUrl === null ? null : `${publicUrl.replace(/\/+$/, "")}/login/oauth2/code/`;
    const filled =
        kind !== null &&
        (kind !== "oidc" || (slug !== "" && issuer.trim() !== "")) &&
        clientId.trim() !== "" &&
        secret !== "";
    return (
        <Dialog
            open={open}
            onOpenChange={close}
            title="Add sign-in provider"
            actions={
                <>
                    <Button
                        onClick={() => {
                            close(false);
                        }}
                    >
                        Cancel
                    </Button>
                    <Button
                        variant="primary"
                        type="submit"
                        form={FORM}
                        disabled={!filled}
                        busy={add.isPending}
                    >
                        Add provider
                    </Button>
                </>
            }
        >
            <ChoiceCards
                label="Provider kind"
                choices={KINDS}
                value={kind}
                onValueChange={(value) => {
                    setKind(value);
                    add.reset();
                }}
            />
            {kind === null ? (
                <p className={styles.muted}>Choose one to see its settings.</p>
            ) : (
                <form id={FORM} className={styles.form} onSubmit={submit}>
                    <Guides kind={kind} />
                    <TextField
                        label="Name"
                        value={name}
                        placeholder={kind === "github" ? "GitHub" : "For example Google"}
                        help={
                            kind === "github"
                                ? "Shown on the sign-in button."
                                : "Shown on the sign-in button, and part of the redirect URI."
                        }
                        onChange={(event) => {
                            setName(event.target.value);
                        }}
                    />
                    {kind === "oidc" && (
                        <TextField
                            label="Issuer URL"
                            value={issuer}
                            placeholder="https://accounts.google.com"
                            help="Google: https://accounts.google.com. Entra ID: https://login.microsoftonline.com/<tenant ID>/v2.0. Okta: your Okta domain. Keycloak: https://<host>/realms/<realm>."
                            onChange={(event) => {
                                setIssuer(event.target.value);
                            }}
                        />
                    )}
                    <div className={styles.pair}>
                        <TextField
                            label="Client ID"
                            value={clientId}
                            autoComplete="off"
                            onChange={(event) => {
                                setClientId(event.target.value);
                            }}
                        />
                        <TextField
                            label="Client secret"
                            type="password"
                            value={secret}
                            autoComplete="new-password"
                            onChange={(event) => {
                                setSecret(event.target.value);
                            }}
                        />
                    </div>
                    <div className={styles.group}>
                        <span className={styles.label}>Redirect URI to register</span>
                        {redirectBase !== null && (
                            <CodeBlock
                                small
                                copy={{
                                    text: slug === "" ? null : redirectBase + slug,
                                    what: "redirect URI",
                                }}
                            >
                                {redirectBase}
                                {slug === "" ? <CodeSlot>name</CodeSlot> : slug}
                            </CodeBlock>
                        )}
                        <p className={styles.muted}>
                            {slug === ""
                                ? "Its last part comes from the name you type above."
                                : "Enter it at the provider exactly as shown. It follows the name, so a different name needs a different URI."}
                        </p>
                    </div>
                    {add.isError && (
                        <Notice tone="danger" title="The provider was not added" live>
                            <p>{add.error.message}</p>
                        </Notice>
                    )}
                </form>
            )}
        </Dialog>
    );
}
