import { RotateCw } from "lucide-react";
import { Button } from "../Button/Button";
import { EmptyState, type EmptyStateSize } from "../EmptyState/EmptyState";
import styles from "./ErrorState.module.css";
import { describeFailure } from "./failure";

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
 * Where a load failed, in place of what it would have shown: what {@link describeFailure} says
 * (the backend's title, detail and reason, or that Ratchet UI could not be reached), and Try again.
 */
export function ErrorState({ error, onRetry, retrying = false, size }: ErrorStateProps) {
    const failure = describeFailure(error);
    const retry = (
        <Button small busy={retrying} onClick={onRetry}>
            {!retrying && <RotateCw aria-hidden="true" />}
            Try again
        </Button>
    );
    return (
        <EmptyState
            title={failure.title}
            text={failure.detail}
            action={retry}
            size={size}
            role="alert"
        >
            {failure.reason !== null && <code className={styles.reason}>{failure.reason}</code>}
        </EmptyState>
    );
}
