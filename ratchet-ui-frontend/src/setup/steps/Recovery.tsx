import { ShieldCheck, UserX } from "lucide-react";
import { api, done, read } from "../../api/client";
import type { SettingSource } from "../../api/values";
import type { Choice } from "../../components/ChoiceCards/ChoiceCards";
import { Notice } from "../../components/Notice/Notice";
import { ChoiceStep } from "./ChoiceStep";
import styles from "./steps.module.css";

const UNCHECKED = "unchecked";
const CHECKED = "checked";

const CHOICES: readonly Choice[] = [
    {
        value: UNCHECKED,
        title: "Not checked",
        detail: "Recommended. Other admins keep their rights unless the person chooses otherwise.",
        icon: <ShieldCheck aria-hidden />,
    },
    {
        value: CHECKED,
        title: "Checked",
        detail: "The box starts ticked. Finishing as is removes every other admin.",
        icon: <UserX aria-hidden />,
    },
];

function choiceOf(clear: boolean | null | undefined): string | null {
    if (clear === null || clear === undefined) {
        return null;
    }

    return clear ? CHECKED : UNCHECKED;
}

/** Step 9: whether a finished recovery offers to clear the other admins, ticked or not. */
export function Recovery() {
    return (
        <ChoiceStep
            title="Recovery"
            intro="If every admin is locked out, someone with access to this host can run recovery with a token from the log."
            text={
                <p className={styles.text}>
                    Recovery never removes admins by itself. When a recovery finishes, the person
                    running it may tick "Clear the other admins". This sets whether that box starts
                    ticked.
                </p>
            }
            after={
                <Notice tone="info">
                    <p>
                        Every recovery is audited. Other admins see a banner at their next sign-in.
                    </p>
                </Notice>
            }
            label="When a recovery finishes, offer to clear the other admins"
            choices={CHOICES}
            initial={UNCHECKED}
            queryKey={["setup", "recovery"]}
            read={async () => {
                const r = await read(api.GET("/api/setup/recovery"));
                return {
                    value: choiceOf(r.clearAdminsByDefault),
                    source: r.source as SettingSource,
                };
            }}
            save={(value) =>
                done(
                    api.PUT("/api/setup/recovery", {
                        body: { clearAdminsByDefault: value === CHECKED },
                    }),
                )
            }
            next="/setup/unlock"
        />
    );
}
