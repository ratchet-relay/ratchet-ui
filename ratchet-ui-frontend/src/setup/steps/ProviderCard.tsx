import { useMutation } from "@tanstack/react-query";
import { useEffect, useRef, type ReactNode } from "react";
import { api, done, read } from "../../api/client";
import type { components } from "../../api/schema.gen";
import type { ProviderLogo as Logo } from "../../api/values";
import { Badge } from "../../components/Badge/Badge";
import { Button } from "../../components/Button/Button";
import { KeyValue } from "../../components/KeyValue/KeyValue";
import { Notice } from "../../components/Notice/Notice";
import { ProviderLogo } from "../../components/ProviderLogo/ProviderLogo";
import styles from "./steps.module.css";

type LoginMethod = components["schemas"]["LoginMethodResponse"];

interface ProviderCardProps {
    method: LoginMethod;
    /** After the backend removed it. */
    onRemoved: () => void;
}

/** One provider of the authentication step: its settings, Test and Remove. */
export function ProviderCard({ method, onRemoved }: ProviderCardProps) {
    const result = useRef<HTMLDivElement>(null);
    const test = useMutation({
        mutationFn: () =>
            read(
                api.POST("/api/setup/login-methods/{slug}/test", {
                    params: { path: { slug: method.slug } },
                }),
            ),
    });
    const remove = useMutation({
        mutationFn: () =>
            done(
                api.DELETE("/api/setup/login-methods/{slug}", {
                    params: { path: { slug: method.slug } },
                }),
            ),
        onSuccess: onRemoved,
    });
    const tested = test.data !== undefined || test.isError;
    useEffect(() => {
        if (tested) {
            result.current?.scrollIntoView({ block: "nearest" });
        }
    }, [tested]);
    const rows: [string, ReactNode][] = [];
    const issuer = method.issuer ?? null;
    const redirectUri = method.redirectUri ?? null;
    const logo = (method.logo ?? null) as Logo | null;

    if (issuer !== null) {
        rows.push(["Issuer", <code>{issuer}</code>]);
    }

    rows.push(["Client ID", <code>{method.clientId ?? "not set"}</code>]);

    if (redirectUri !== null) {
        rows.push(["Redirect URI", <code>{redirectUri}</code>]);
    }

    return (
        <article className={styles.box} aria-label={method.name}>
            <div className={styles.boxHead}>
                <div className={styles.inline}>
                    {logo !== null && <ProviderLogo logo={logo} />}
                    <h3 className={styles.boxTitle}>{method.name}</h3>
                    <Badge>{method.kind === "github" ? "GitHub" : "OIDC"}</Badge>
                    {method.preset && <Badge>Set by the config</Badge>}
                    {method.kind === "oidc" && method.verifiesEmail && (
                        <Badge>Addresses counted as verified</Badge>
                    )}
                </div>
                {!method.preset && (
                    <Button
                        variant="ghost"
                        small
                        busy={remove.isPending}
                        aria-label={`Remove ${method.name}`}
                        onClick={() => {
                            remove.mutate();
                        }}
                    >
                        Remove
                    </Button>
                )}
            </div>
            <KeyValue rows={rows} />
            <div className={styles.boxHead}>
                <div ref={result} className={styles.result} role="status">
                    {test.isPending && <span className={styles.muted}>Testing</span>}
                    {test.data?.ok === true && (
                        <span className={styles.ok}>Test sign-in reached the provider</span>
                    )}
                    {test.data?.ok === false && (
                        <span className={styles.unusable}>
                            {test.data.problem ?? "The provider did not answer as expected"}
                        </span>
                    )}
                    {test.isError && <span className={styles.unusable}>{test.error.message}</span>}
                    {!test.isPending && !tested && (
                        <span className={styles.muted}>Not tested yet</span>
                    )}
                </div>
                <Button
                    small
                    busy={test.isPending}
                    onClick={() => {
                        test.mutate();
                    }}
                >
                    Test
                </Button>
            </div>
            {remove.isError && (
                <Notice tone="danger" title="The provider was not removed" live>
                    <p>{remove.error.message}</p>
                </Notice>
            )}
        </article>
    );
}
