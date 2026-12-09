import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { Navigate, useNavigate } from "react-router";
import type { SettingSource } from "../../api/values";
import { Button } from "../../components/Button/Button";
import { ChoiceCards, type Choice } from "../../components/ChoiceCards/ChoiceCards";
import { Notice } from "../../components/Notice/Notice";
import { Spinner } from "../../components/Spinner/Spinner";
import { needsToken, TOKEN_AGAIN } from "../setupSession";
import { SETUP_STATUS_KEY } from "../useSetupStatus";
import { WizardStep } from "../WizardStep";
import styles from "./steps.module.css";

/** A setting as a choice step reads it: the picked value (null before one is set) and its source. */
export interface ChoiceSetting {
    value: string | null;
    source: SettingSource;
}

interface ChoiceStepProps {
    title: string;
    intro: string;
    /** Above the cards. */
    text?: ReactNode;
    /** Under the cards. */
    after?: ReactNode;
    label: string;
    choices: readonly Choice[];
    /** The card picked before a value is set. */
    initial: string;
    /** The query key of the setting. */
    queryKey: readonly string[];
    read: () => Promise<ChoiceSetting>;
    save: (value: string) => Promise<unknown>;
    /** The address after this step. */
    next: string;
}

/**
 * A step that sets one value by picking a card (Registration, Recovery). The stored value, or the
 * config file's, is picked when the step opens; Continue saves the pick and goes on.
 */
export function ChoiceStep(props: ChoiceStepProps) {
    const setting = useQuery({ queryKey: props.queryKey, queryFn: props.read });

    if (needsToken(setting.error)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    if (setting.isSuccess) {
        return <ChoiceForm {...props} setting={setting.data} />;
    }

    return (
        <WizardStep
            title={props.title}
            intro={props.intro}
            action={
                <Button variant="primary" disabled>
                    Continue
                </Button>
            }
        >
            {setting.isError ? (
                <Notice tone="danger" title="This step cannot be read" live>
                    <p>{setting.error.message}</p>
                </Notice>
            ) : (
                <p className={styles.inline}>
                    <Spinner />
                    Reading the setting
                </p>
            )}
        </WizardStep>
    );
}

function ChoiceForm(props: ChoiceStepProps & { setting: ChoiceSetting }) {
    const { setting } = props;
    const navigate = useNavigate();
    const queryClient = useQueryClient();
    const [value, setValue] = useState(setting.value ?? props.initial);
    const save = useMutation({
        mutationFn: () => props.save(value),
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: props.queryKey });
            await queryClient.invalidateQueries({ queryKey: SETUP_STATUS_KEY });
            await navigate(props.next);
        },
    });

    if (needsToken(save.error)) {
        return <Navigate to={TOKEN_AGAIN} replace />;
    }

    return (
        <WizardStep
            title={props.title}
            intro={props.intro}
            action={
                <Button
                    variant="primary"
                    busy={save.isPending}
                    onClick={() => {
                        save.mutate();
                    }}
                >
                    Continue
                </Button>
            }
        >
            {props.text}
            <ChoiceCards
                label={props.label}
                choices={props.choices}
                value={value}
                onValueChange={(picked) => {
                    setValue(picked);
                    save.reset();
                }}
            />
            {setting.source === "property" && (
                <p className={styles.muted}>
                    The config file sets this. What you pick here replaces it.
                </p>
            )}
            {props.after}
            {save.isError && (
                <Notice tone="danger" title="Not saved" live>
                    <p>{save.error.message}</p>
                </Notice>
            )}
        </WizardStep>
    );
}
