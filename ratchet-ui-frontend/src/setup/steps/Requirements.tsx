import { Check } from "lucide-react";
import { useState } from "react";
import { useNavigate } from "react-router";
import { Button } from "../../components/Button/Button";
import { Checkbox } from "../../components/Checkbox/Checkbox";
import { WizardStep } from "../WizardStep";
import styles from "./steps.module.css";

/** Where the README says how to install and configure the app. */
export const INSTALL_URL = "https://github.com/ratchet-relay/ratchet-ui#run";

const NEEDS = [
    ["Access to this app's log", "The setup token is printed there."],
    [
        "A copy of the master key kept outside this host, or knowing who keeps it",
        "The Master key step asks you to confirm it before it binds the key.",
    ],
    [
        "How people will sign in",
        "Local accounts, and optionally an OIDC provider or a GitHub app: its client ID and secret. The step shows the callback address to register.",
    ],
    [
        "An SMTP server, if local accounts are on",
        "Host, port, user and password if any, a from address, and an address you can read for the test code.",
    ],
    [
        "Right after setup: a cluster to add",
        "One node's address, its server CA, and a certificate with admin on * (or someone who can sign an intermediate CA for this app).",
    ],
] as const;

/** Step 1: what setup asks for. Nothing is saved. */
export function Requirements() {
    const navigate = useNavigate();
    const [ready, setReady] = useState(false);
    return (
        <WizardStep
            title="Before you start"
            intro="Nothing is saved on this step. Setup asks for these; have them at hand."
            footerStart={
                <Checkbox checked={ready} onCheckedChange={setReady} strong>
                    I have these ready
                </Checkbox>
            }
            reason={ready ? undefined : "Check the box to start."}
            action={
                <Button
                    variant="primary"
                    disabled={!ready}
                    onClick={() => {
                        void navigate("/setup/token");
                    }}
                >
                    Start
                </Button>
            }
        >
            <ul className={styles.checklist}>
                {NEEDS.map(([need, detail]) => (
                    <li key={need}>
                        <span className={styles.tick} aria-hidden="true">
                            <Check />
                        </span>
                        <span className={styles.need}>
                            <span>{need}</span>
                            <span className={styles.detail}>{detail}</span>
                        </span>
                    </li>
                ))}
            </ul>
            <p className={styles.muted}>
                The config file, certificate, database and master key were prepared before the app
                started. <a href={INSTALL_URL}>How to install</a>
            </p>
        </WizardStep>
    );
}
