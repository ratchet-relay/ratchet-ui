import type { components } from "../api/schema.gen";
import type { SetupStepId, StepState } from "../api/values";

export type SetupStatus = components["schemas"]["SetupResponse"];

/** A screen of the wizard: its address under `/setup/`, its name, and the backend's step if any. */
interface Screen {
    path: string;
    title: string;
    step: SetupStepId | null;
}

/**
 * The wizard's screens in order. `GET /api/setup` lists the backend's steps; Requirements (nothing
 * saved) and Environment (read only) are the frontend's own.
 */
export const SCREENS: readonly Screen[] = [
    { path: "requirements", title: "Requirements", step: null },
    { path: "token", title: "Setup token", step: "token" },
    { path: "environment", title: "Environment", step: null },
    { path: "master-key", title: "Master key", step: "masterKey" },
    { path: "authentication", title: "Authentication", step: "authentication" },
    { path: "email", title: "Email", step: "smtp" },
    { path: "first-account", title: "First account", step: "firstAccount" },
    { path: "registration", title: "Registration", step: "registration" },
    { path: "recovery", title: "Recovery", step: "recovery" },
    { path: "unlock", title: "Unlock", step: "unlock" },
];

/** A screen in the step list, with where it stands. */
export interface ScreenState {
    path: string;
    title: string;
    state: StepState;
}

/**
 * Where each screen stands. A backend step says itself; a screen of the frontend's own is done once
 * the wizard is past it (the current screen is later, or a later step is done).
 *
 * @param status `GET /api/setup`
 * @param current the shown screen's path
 */
export function screenStates(status: SetupStatus, current: string): ScreenState[] {
    const states = new Map(status.steps.map((s) => [s.id, s.state as StepState]));
    const at = SCREENS.findIndex((s) => s.path === current);
    return SCREENS.map((screen, index) => {
        if (screen.step !== null) {
            return { ...screen, state: states.get(screen.step) ?? "todo" };
        }

        const laterDone = SCREENS.slice(index + 1).some(
            (s) => s.step !== null && (states.get(s.step) ?? "todo") !== "todo",
        );
        return { ...screen, state: index < at || laterDone ? "done" : "todo" };
    });
}

/**
 * Where a wizard opened at `/setup` starts: Requirements before the token, else the backend's next
 * step.
 */
export function startPath(status: SetupStatus): string {
    const token = status.steps.find((s) => s.id === "token");

    if (token === undefined || token.state === "todo") {
        return "requirements";
    }

    return SCREENS.find((s) => s.step === status.next)?.path ?? "unlock";
}

/** The screen after this one, or null after the last. */
export function nextPath(path: string): string | null {
    const index = SCREENS.findIndex((s) => s.path === path);
    return SCREENS[index + 1]?.path ?? null;
}

/** The screen before this one, or null before the first. */
export function previousPath(path: string): string | null {
    const index = SCREENS.findIndex((s) => s.path === path);
    return index > 0 ? (SCREENS[index - 1]?.path ?? null) : null;
}
