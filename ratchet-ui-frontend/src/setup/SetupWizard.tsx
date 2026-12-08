import { Check } from "lucide-react";
import { Outlet, useParams } from "react-router";
import { Notice } from "../components/Notice/Notice";
import { ProductMark } from "../components/ProductMark/ProductMark";
import { Spinner } from "../components/Spinner/Spinner";
import { screenStates, type ScreenState } from "./screens";
import styles from "./SetupWizard.module.css";
import { useSetupStatus } from "./useSetupStatus";

/**
 * The setup wizard's frame: one card of fixed height, the product mark and the step list at the
 * left, the shown step at the right (its own header, scrolling body and footer).
 */
export function SetupWizard() {
    const status = useSetupStatus();
    const current = useParams().step ?? "";
    return (
        <main className={styles.page}>
            <div className={styles.card}>
                <div className={styles.side}>
                    <div className={styles.mark}>
                        <ProductMark place="wizard" />
                    </div>
                    {status.data !== undefined && (
                        <StepList screens={screenStates(status.data, current)} current={current} />
                    )}
                </div>
                <div className={styles.content}>
                    {status.isPending && (
                        <p className={styles.loading}>
                            <Spinner />
                            Loading setup
                        </p>
                    )}
                    {status.isError && (
                        <Notice tone="danger" title="Setup cannot be read" live>
                            <p>{status.error.message}</p>
                        </Notice>
                    )}
                    {status.isSuccess && <Outlet />}
                </div>
            </div>
        </main>
    );
}

interface StepListProps {
    screens: ScreenState[];
    current: string;
}

function StepList({ screens, current }: StepListProps) {
    return (
        <nav aria-label="Setup steps">
            <ol className={styles.steps}>
                {screens.map((screen, index) => (
                    <StepItem
                        key={screen.path}
                        screen={screen}
                        number={index + 1}
                        current={screen.path === current}
                    />
                ))}
            </ol>
        </nav>
    );
}

interface StepItemProps {
    screen: ScreenState;
    number: number;
    current: boolean;
}

function StepItem({ screen, number, current }: StepItemProps) {
    const finished = screen.state !== "todo";
    const classes = [styles.step, current ? styles.current : "", finished ? styles.done : ""];
    const word = screen.state === "preset" ? "set by the config" : finished ? "done" : "";
    return (
        <li className={classes.join(" ").trim()} aria-current={current ? "step" : undefined}>
            <span className={styles.stepMark} aria-hidden="true">
                {finished && !current ? <Check /> : number}
            </span>
            <span>{screen.title}</span>
            {word !== "" && <span className={styles.hidden}>({word})</span>}
        </li>
    );
}
