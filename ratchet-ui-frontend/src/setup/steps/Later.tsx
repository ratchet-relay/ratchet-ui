import { Button } from "../../components/Button/Button";
import { WizardStep } from "../WizardStep";
import styles from "./steps.module.css";

interface LaterProps {
    title: string;
    slice: string;
}

/** A step the wizard lists before its slice builds it. */
export function Later({ title, slice }: LaterProps) {
    return (
        <WizardStep
            title={title}
            intro={`This step comes with ${slice}.`}
            action={
                <Button variant="primary" disabled>
                    Continue
                </Button>
            }
        >
            <p className={styles.muted}>Not built yet.</p>
        </WizardStep>
    );
}
