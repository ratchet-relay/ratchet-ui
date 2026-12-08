import { useMutation, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Navigate, useNavigate } from "react-router";
import { api, read } from "../../api/client";
import { ApiProblem } from "../../api/problem";
import { Button } from "../../components/Button/Button";
import { Checkbox } from "../../components/Checkbox/Checkbox";
import { KeyValue } from "../../components/KeyValue/KeyValue";
import { Notice } from "../../components/Notice/Notice";
import { Spinner } from "../../components/Spinner/Spinner";
import { needsToken, TOKEN_AGAIN } from "../setupSession";
import { useStatusAnswer } from "../useSetupStatus";
import { WizardStep } from "../WizardStep";
import styles from "./steps.module.css";

const NEXT = "/setup/authentication";

/** Step 4: the installer confirms a copy of the master key is kept; Continue binds it. */
export function MasterKey() {
    const navigate = useNavigate();
    const keepStatus = useStatusAnswer();
    const [kept, setKept] = useState(false);
    const key = useQuery({
        queryKey: ["setup", "master-key"],
        queryFn: () => read(api.GET("/api/setup/master-key")),
    });
    const bind = useMutation({
        mutationFn: () => read(api.PUT("/api/setup/master-key", { body: { keyStored: true } })),
        onSuccess: async (status) => {
            keepStatus(status);
            await navigate(NEXT);
        },
        onError: async (error) => {
            // Bound already (another tab, or Back): go on.
            if (error instanceof ApiProblem && error.is("alreadyDone")) {
                await navigate(NEXT);
            }
        },
    });

    if (needsToken(key.error) || needsToken(bind.error)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    const refused = bind.error instanceof ApiProblem ? bind.error : null;
    const bound = key.data?.bound === true;
    const usable = key.data !== undefined && key.data.keyId !== null;
    const why = refused?.is("outOfOrder") ? refused.message : null;
    const unusable = why !== null;
    const ready = bound || (usable && kept && !unusable);
    return (
        <WizardStep
            title="Master key"
            intro="Encrypts every key the UI stores. Continue binds this key to this install."
            reason={ready || !usable ? undefined : "Confirm you keep a copy."}
            action={
                <Button
                    variant="primary"
                    disabled={!ready}
                    busy={bind.isPending}
                    onClick={() => {
                        if (bound) {
                            void navigate(NEXT);
                        } else {
                            bind.mutate();
                        }
                    }}
                >
                    Continue
                </Button>
            }
        >
            {key.isPending && (
                <p className={styles.inline}>
                    <Spinner />
                    Reading the master key
                </p>
            )}
            {key.isError && (
                <Notice tone="danger" title="The master key step cannot be read" live>
                    <p>{key.error.message}</p>
                </Notice>
            )}
            {key.isSuccess && (
                <>
                    {usable && <KeyValue rows={[["Key ID", <code>{key.data.keyId}</code>]]} />}
                    {bound && (
                        <Notice tone="success" title="This key is bound to this install">
                            <p>Keep your copy of it outside this host.</p>
                        </Notice>
                    )}
                    {!bound && usable && !unusable && (
                        <div className={styles.ack}>
                            <p>{key.data.warning}</p>
                            <Checkbox checked={kept} onCheckedChange={setKept} strong>
                                I keep a copy of this key outside this host
                            </Checkbox>
                        </div>
                    )}
                    {(!usable || unusable) && (
                        <Notice tone="danger" title="This key cannot be used" live={unusable}>
                            <p>
                                {why === null
                                    ? "The master key given cannot be used (see the app's log). "
                                    : `${why}. `}
                                Fix the variable the config file names and restart.
                            </p>
                        </Notice>
                    )}
                </>
            )}
            {bind.isError && !unusable && refused?.is("alreadyDone") !== true && (
                <Notice tone="danger" title="The key was not bound" live>
                    <p>{bind.error.message}</p>
                </Notice>
            )}
        </WizardStep>
    );
}
