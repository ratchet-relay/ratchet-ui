import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterAll, afterEach, beforeAll } from "vitest";
import { resetLock } from "../session/lock";
import { server } from "./server";

// jsdom lays nothing out, so it has no scrolling: a result scrolled into view stays where it is.
Element.prototype.scrollIntoView = () => undefined;
// Nor pointer capture, which Radix's toasts ask about when one is clicked (for a swipe).
Element.prototype.hasPointerCapture = () => false;
Element.prototype.releasePointerCapture = () => undefined;
// Nor ResizeObserver, which Radix's radio buttons use inside a form (to size their hidden input).
globalThis.ResizeObserver = class {
    observe = () => undefined;
    unobserve = () => undefined;
    disconnect = () => undefined;
};

// Every test's calls go to msw; one nobody answers fails the test.
beforeAll(() => {
    server.listen({ onUnhandledFrame: "error" });
});
afterEach(() => {
    cleanup();
    resetLock();
    server.resetHandlers();
    window.localStorage.clear();
    document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT";
});
afterAll(() => {
    server.close();
});
