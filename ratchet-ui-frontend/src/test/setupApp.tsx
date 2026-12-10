import { QueryClientProvider } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import type { SetupStepId, StepState } from "../api/values";
import { createQueryClient } from "../app/queryClient";
import { routes } from "../app/routes";
import { ToastProvider } from "../components/Toast/Toast";
import { UnlockPrompt } from "../session/UnlockPrompt";
import type { SetupStatus } from "../setup/screens";

/** The backend's setup steps in order. */
export const STEP_IDS: readonly SetupStepId[] = [
    "token",
    "masterKey",
    "authentication",
    "smtp",
    "firstAccount",
    "registration",
    "recovery",
    "unlock",
];

/**
 * `GET /api/setup` with the first `done` steps done, and any step's state overridden.
 *
 * @param done how many steps are done, from the first
 * @param states states that differ
 */
export function setupStatus(
    done: number,
    states: Partial<Record<SetupStepId, StepState>> = {},
): SetupStatus {
    const steps = STEP_IDS.map((id, index) => ({
        id,
        position: index + 1,
        state: states[id] ?? (index < done ? "done" : "todo"),
    }));
    return {
        mode: "setup",
        next: steps.find((s) => s.state === "todo")?.id ?? null,
        steps,
    };
}

/** The whole app at an address, as `main.tsx` builds it (with a memory history). */
export function renderApp(path: string) {
    const queryClient = createQueryClient(() => undefined);
    const router = createMemoryRouter(routes(queryClient), { initialEntries: [path] });
    render(
        <QueryClientProvider client={queryClient}>
            <ToastProvider>
                <RouterProvider router={router} />
                <UnlockPrompt />
            </ToastProvider>
        </QueryClientProvider>,
    );
    return router;
}
