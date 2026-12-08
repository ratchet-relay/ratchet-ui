import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterAll, afterEach, beforeAll } from "vitest";
import { server } from "./server";

// jsdom lays nothing out, so it has no scrolling: a result scrolled into view stays where it is.
Element.prototype.scrollIntoView = () => undefined;

// Every test's calls go to msw; one nobody answers fails the test.
beforeAll(() => {
    server.listen({ onUnhandledFrame: "error" });
});
afterEach(() => {
    cleanup();
    server.resetHandlers();
    document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT";
});
afterAll(() => {
    server.close();
});
