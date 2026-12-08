import { describe, expect, it } from "vitest";
import { nextPath, previousPath, screenStates, startPath, type SetupStatus } from "./screens";

const IDS = [
    "token",
    "masterKey",
    "authentication",
    "smtp",
    "firstAccount",
    "registration",
    "recovery",
    "unlock",
] as const;

/** `GET /api/setup` with the first `done` steps done. */
function status(done: number, next: string | null = IDS[done] ?? null): SetupStatus {
    return {
        mode: "setup",
        next,
        steps: IDS.map((id, index) => ({
            id,
            position: index + 1,
            state: index < done ? "done" : "todo",
        })),
    };
}

describe("the wizard's screens", () => {
    it("lists ten screens, the frontend's own among the backend's steps", () => {
        expect(screenStates(status(0), "requirements").map((s) => s.title)).toEqual([
            "Requirements",
            "Setup token",
            "Environment",
            "Master key",
            "Authentication",
            "Email",
            "First account",
            "Registration",
            "Recovery",
            "Unlock",
        ]);
    });

    it("marks the frontend's own screens done once the wizard is past them", () => {
        const states = (current: string, done: number) =>
            screenStates(status(done), current).map((s) => s.state);

        expect(states("requirements", 0).slice(0, 3)).toEqual(["todo", "todo", "todo"]);
        expect(states("environment", 1).slice(0, 3)).toEqual(["done", "done", "todo"]);
        expect(states("environment", 2).slice(0, 3)).toEqual(["done", "done", "done"]);
    });

    it("keeps a preset step's state", () => {
        const preset = status(0);
        preset.steps[3] = { id: "smtp", position: 4, state: "preset" };

        expect(screenStates(preset, "token")[5]).toMatchObject({ title: "Email", state: "preset" });
    });

    it("starts at Requirements before the token, else at the backend's next step", () => {
        expect(startPath(status(0))).toBe("requirements");
        expect(startPath(status(1))).toBe("master-key");
        expect(startPath(status(3))).toBe("email");
    });

    it("steps forward and back through the list", () => {
        expect(nextPath("token")).toBe("environment");
        expect(nextPath("unlock")).toBeNull();
        expect(previousPath("master-key")).toBe("environment");
        expect(previousPath("requirements")).toBeNull();
    });
});
