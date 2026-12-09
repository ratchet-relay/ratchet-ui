import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
    RELOAD_WAIT_MS,
    RELOADED_AT,
    reloadWhenCodeIsMissing,
    type ReloadTarget,
} from "./missingCode";

/** A window that records reloads and keeps the real session storage. */
function fakeWindow(): { target: ReloadTarget; events: EventTarget; reload: () => void } {
    const events = new EventTarget();
    const reload = vi.fn();
    const target = {
        addEventListener: events.addEventListener.bind(events),
        sessionStorage: window.sessionStorage,
        location: { reload },
    } as unknown as ReloadTarget;
    return { target, events, reload };
}

function missingFile(events: EventTarget): void {
    events.dispatchEvent(new Event("vite:preloadError", { cancelable: true }));
}

describe("reloadWhenCodeIsMissing", () => {
    beforeEach(() => {
        vi.useFakeTimers();
        vi.setSystemTime(new Date("2026-12-09T12:00:00Z"));
        window.sessionStorage.clear();
    });

    afterEach(() => {
        vi.useRealTimers();
    });

    it("reloads when a code file is missing", () => {
        const { target, events, reload } = fakeWindow();
        reloadWhenCodeIsMissing(target);

        missingFile(events);

        expect(reload).toHaveBeenCalledOnce();
        expect(window.sessionStorage.getItem(RELOADED_AT)).toBe(String(Date.now()));
    });

    it("leaves a file still missing right after a reload to the error page", () => {
        const { target, events, reload } = fakeWindow();
        window.sessionStorage.setItem(RELOADED_AT, String(Date.now() - 1000));
        reloadWhenCodeIsMissing(target);

        missingFile(events);

        expect(reload).not.toHaveBeenCalled();
    });

    it("reloads again once the wait is over", () => {
        const { target, events, reload } = fakeWindow();
        window.sessionStorage.setItem(RELOADED_AT, String(Date.now() - RELOAD_WAIT_MS));
        reloadWhenCodeIsMissing(target);

        missingFile(events);

        expect(reload).toHaveBeenCalledOnce();
    });
});
