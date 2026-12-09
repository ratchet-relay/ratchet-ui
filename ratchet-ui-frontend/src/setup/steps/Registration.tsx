import { DoorOpen, UserCheck } from "lucide-react";
import { api, done, read } from "../../api/client";
import type { RegistrationMode, SettingSource } from "../../api/values";
import type { Choice } from "../../components/ChoiceCards/ChoiceCards";
import { ChoiceStep } from "./ChoiceStep";

const CHOICES: readonly (Choice & { value: RegistrationMode })[] = [
    {
        value: "approval",
        title: "Approval",
        detail: "An admin approves each new account. Pending shows them.",
        icon: <UserCheck aria-hidden />,
    },
    {
        value: "open",
        title: "Open",
        detail: "Anyone from an allowed domain can start right away.",
        icon: <DoorOpen aria-hidden />,
    },
];

/** Step 8: whether new people start right after they register, or wait for an admin. */
export function Registration() {
    return (
        <ChoiceStep
            title="Registration"
            intro="Whether new people can use the UI right after they register, or wait for an admin."
            label="New accounts"
            choices={CHOICES}
            initial="approval"
            queryKey={["setup", "registration"]}
            read={async () => {
                const r = await read(api.GET("/api/setup/registration"));
                return { value: r.mode ?? null, source: r.source as SettingSource };
            }}
            save={(mode) => done(api.PUT("/api/setup/registration", { body: { mode } }))}
            next="/setup/recovery"
        />
    );
}
