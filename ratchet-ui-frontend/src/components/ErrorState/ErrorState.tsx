import { RotateCw } from "lucide-react";
import { ApiProblem } from "../../api/problem";
import { Button } from "../Button/Button";
import { EmptyState, type EmptyStateSize } from "../EmptyState/EmptyState";
import styles from "./ErrorState.module.css";

interface ErrorStateProps {
    /** What the load threw: an {@link ApiProblem} from `api`, or anything else. */
    error: unknown;
    /** Runs the load again (the query's `refetch`). */
    onRetry: () => void;
    /** The load runs again: Try again shows it and takes no clicks. */
    retrying?: boolean;
    size?: EmptyStateSize;
}

/**
 * Where a load failed, in place of what it would have shown. With the backend's problem: its title,
 * detail and reason. Without one (no answer, or one not understood): that Ratchet UI could not be
 * reached. Try again either way.
 */
export function ErrorState({ error, onRetry, retrying = false, size }: ErrorStateProps) {
    const problem = error instanceof ApiProblem && error.reason !== null ? error : null;
    const retry = (
        <Button small busy={retrying} onClick={onRetry}>
            {!retrying && <RotateCw aria-hidden="true" />}
            Try again
        </Button>
    );

    if (problem === null) {
        return (
            <EmptyState
                title="Could not reach Ratchet UI"
                text="Check your connection, then try again."
                action={retry}
                size={size}
                role="alert"
            />
        );
    }

    return (
        <EmptyState
            title={problem.body.title}
            text={problem.body.detail ?? undefined}
            action={retry}
            size={size}
            role="alert"
        >
            <code className={styles.reason}>{problem.reason}</code>
        </EmptyState>
    );
}
