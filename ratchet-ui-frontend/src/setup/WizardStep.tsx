import type { ReactNode } from "react";
import { useNavigate, useParams } from "react-router";
import { Button } from "../components/Button/Button";
import { previousPath, SCREENS } from "./screens";
import styles from "./WizardStep.module.css";

interface WizardStepProps {
    title: string;
    /** One line under the title. */
    intro: string;
    /** The step's primary action, at the right of the footer. */
    action: ReactNode;
    /** Why the action is disabled, beside it. */
    reason?: string;
    /** In place of Back at the left of the footer (Requirements' acknowledgment). */
    footerStart?: ReactNode;
    /** The step's content: it scrolls, so the footer never moves. */
    children: ReactNode;
}

/** One step's right column: "Step N of M", the title and intro, the body, the footer. */
export function WizardStep({
    title,
    intro,
    action,
    reason,
    footerStart,
    children,
}: WizardStepProps) {
    const path = useParams().step ?? "";
    const navigate = useNavigate();
    const position = SCREENS.findIndex((s) => s.path === path) + 1;
    const back = previousPath(path);
    return (
        <section className={styles.step} aria-labelledby="wizard-step-title">
            <header className={styles.header}>
                <p className={styles.position}>
                    Step {position} of {SCREENS.length}
                </p>
                <h1 className={styles.title} id="wizard-step-title">
                    {title}
                </h1>
                <p className={styles.intro}>{intro}</p>
            </header>
            <div className={styles.body}>{children}</div>
            <footer className={styles.footer}>
                {footerStart ??
                    (back !== null && (
                        <Button
                            onClick={() => {
                                void navigate(`/setup/${back}`);
                            }}
                        >
                            Back
                        </Button>
                    ))}
                <div className={styles.end}>
                    {reason !== undefined && <span className={styles.reason}>{reason}</span>}
                    {action}
                </div>
            </footer>
        </section>
    );
}
