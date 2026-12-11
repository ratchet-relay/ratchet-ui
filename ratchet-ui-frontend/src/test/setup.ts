import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import type { UnhandledFrameHandle } from "msw";
import { afterAll, afterEach, beforeAll, beforeEach } from "vitest";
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

// Each call carries the number of the test that made it in this header: msw sees a copy of the
// request, sometimes only after that test ended.
const TEST_HEADER = "x-test";
let tests = 0;
// The number new calls carry; null between tests.
let making: number | null = null;
// The test whose unanswered calls are kept, until its afterEach checks them.
let checking: { test: number; unanswered: string[] } | null = null;
let fetchOfMsw: typeof globalThis.fetch | null = null;

// A call no handler answers fails: the page sees a failed call, and the test that made it fails.
// A call made after its test ended counts for no test.
const refuse: UnhandledFrameHandle = ({ frame }) => {
    const { request } = frame.data as { request?: Request };
    const call = request === undefined ? frame.protocol : `${request.method} ${request.url}`;

    if (checking !== null && request?.headers.get(TEST_HEADER) === String(checking.test)) {
        checking.unanswered.push(call);
    }

    throw new Error(`No handler answers ${call}`);
};

beforeAll(() => {
    server.listen({ onUnhandledFrame: refuse });
    const intercepted = globalThis.fetch;
    fetchOfMsw = intercepted;
    globalThis.fetch = (input, init) => {
        const request = new Request(input, init);

        if (making !== null) {
            request.headers.set(TEST_HEADER, String(making));
        }

        return intercepted(request);
    };
});
beforeEach(() => {
    tests += 1;
    making = tests;
    checking = { test: tests, unanswered: [] };
});
afterEach(async () => {
    making = null;
    // Let the calls the test made reach msw.
    await new Promise((resolve) => setTimeout(resolve, 0));
    const unanswered = checking?.unanswered ?? [];
    checking = null;
    cleanup();
    resetLock();
    server.resetHandlers();
    window.localStorage.clear();
    document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT";

    if (unanswered.length > 0) {
        throw new Error(`No handler answered these calls:\n${unanswered.join("\n")}`);
    }
});
afterAll(() => {
    if (fetchOfMsw !== null) {
        globalThis.fetch = fetchOfMsw;
    }

    server.close();
});
