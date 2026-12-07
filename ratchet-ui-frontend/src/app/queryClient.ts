import { MutationCache, QueryCache, QueryClient } from "@tanstack/react-query";
import { ApiProblem, NO_ANSWER } from "../api/problem";
import { setLocked } from "../session/locked";

/** How often a query is tried again after an answer that says to (writes never are). */
const RETRIES = 3;

/** The problems that mean the app's mode changed under it: boot runs again. */
const MODE_REASONS = ["clusterStep", "recovery"] as const;

/**
 * What every failed call does, in one place (`f1.md` section 3): a lost session or a changed mode
 * runs boot again, 423 marks the session locked. Everything else is the screen's to show.
 *
 * @param error what the call threw
 * @param reboot runs boot again (the router revalidates)
 */
export function onProblem(error: unknown, reboot: () => void): void {
    if (!(error instanceof ApiProblem)) {
        return;
    }

    if (error.status === 423 && error.is("locked")) {
        setLocked(true);
        return;
    }

    const modeChanged =
        error.status === 503 &&
        (error.reason === null || MODE_REASONS.some((reason) => error.is(reason)));

    if (error.status === 401 || modeChanged) {
        reboot();
    }
}

/** Whether a query tries again: a retryable answer, or none at all, up to {@link RETRIES} times. */
export function retry(failures: number, error: unknown): boolean {
    if (!(error instanceof ApiProblem) || failures >= RETRIES) {
        return false;
    }

    return error.status === NO_ANSWER || (error.status === 503 && error.retryable);
}

/** The wait before trying again: the answer's `Retry-After`, else one, two, four seconds. */
export function retryDelay(failures: number, error: unknown): number {
    if (error instanceof ApiProblem && error.retryAfter !== null) {
        return error.retryAfter * 1000;
    }

    return 1000 * 2 ** failures;
}

/**
 * The app's query client.
 *
 * @param reboot runs boot again
 */
export function createQueryClient(reboot: () => void): QueryClient {
    return new QueryClient({
        queryCache: new QueryCache({
            onError: (error) => {
                onProblem(error, reboot);
            },
        }),
        mutationCache: new MutationCache({
            onError: (error) => {
                onProblem(error, reboot);
            },
        }),
        defaultOptions: {
            queries: { retry, retryDelay, refetchOnWindowFocus: false },
            mutations: { retry: false },
        },
    });
}
