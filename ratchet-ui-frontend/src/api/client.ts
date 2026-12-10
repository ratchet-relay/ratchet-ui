import createClient, { type Middleware } from "openapi-fetch";
import { askUnlock, type UnlockMethods } from "../session/lock";
import { ApiProblem } from "./problem";
import type { paths } from "./schema.gen";

/** The cookie Spring Security keeps the CSRF token in. */
const CSRF_COOKIE = "XSRF-TOKEN";

/** The header it expects the token back in, on every call but GET and HEAD. */
const CSRF_HEADER = "X-XSRF-TOKEN";

/**
 * Sends the CSRF token, read from its cookie at each call (it changes at sign-in), and turns a
 * failed fetch (no answer at all) into an {@link ApiProblem}.
 */
const csrfAndNoAnswer: Middleware = {
    onRequest({ request }) {
        return withCsrf(request);
    },
    onError({ error }) {
        return ApiProblem.noAnswer(error);
    },
};

/**
 * The client for every call, typed by path from the OpenAPI document: `api.GET("/api/session")`.
 * Wrap a call in {@link read} or {@link done} to get its body or an {@link ApiProblem}.
 */
export const api = createClient<paths>({
    // The page's own origin: the API is served beside it (or proxied there by Vite).
    baseUrl: globalThis.location.origin,
    credentials: "same-origin",
    headers: { Accept: "application/json" },
    fetch: send,
});
api.use(csrfAndNoAnswer);

/**
 * Sends a request. When it meets locked keys (423 `locked`), asks the user to unlock (one dialog
 * for every call waiting) and sends it once more; when the user cancels, gives back the 423, which
 * the caller shows as any other problem.
 */
async function send(request: Request): Promise<Response> {
    const again = request.clone();
    // Looked up at each call, not kept from load, so a test's fake fetch is used.
    const response = await globalThis.fetch(request);
    const methods = await lockedBy(response);

    if (methods === null || !(await askUnlock(methods, true))) {
        return response;
    }

    return globalThis.fetch(withCsrf(again));
}

/** What a 423 `locked` answer says unlocks the keys; null for any other answer. */
async function lockedBy(response: Response): Promise<UnlockMethods | null> {
    if (response.status !== 423) {
        return null;
    }

    const body: unknown = await response
        .clone()
        .json()
        .catch(() => null);

    if (body === null || typeof body !== "object" || !("reason" in body)) {
        return null;
    }

    if (body.reason !== "locked") {
        return null;
    }

    const list = "unlockWith" in body && Array.isArray(body.unlockWith) ? body.unlockWith : [];
    return { passkey: list.includes("passkey"), passphrase: list.includes("passphrase") };
}

/** The request with the CSRF token, read from its cookie now (it changes at sign-in). */
function withCsrf(request: Request): Request {
    if (request.method === "GET" || request.method === "HEAD") {
        return request;
    }

    const token = cookie(CSRF_COOKIE);

    if (token !== null) {
        request.headers.set(CSRF_HEADER, token);
    }

    return request;
}

/** What an `api` call resolves to (the part {@link read} and {@link done} use). */
interface Answer<T> {
    data?: T;
    error?: unknown;
    response: Response;
}

/**
 * The body of a call that answers with one.
 *
 * @param call an `api` call
 * @returns its body
 * @throws ApiProblem for any answer outside 2xx, or when no answer came
 */
export async function read<T>(call: Promise<Answer<T>>): Promise<T> {
    const { data, error, response } = await call;

    if (!response.ok) {
        throw ApiProblem.of(response, error);
    }

    if (data === undefined) {
        throw new ApiProblem({ status: response.status, title: "The answer had no body." });
    }

    return data;
}

/**
 * Waits for a call whose body does not matter (a 204, or an answer only its status tells).
 *
 * @param call an `api` call
 * @throws ApiProblem for any answer outside 2xx, or when no answer came
 */
export async function done(call: Promise<Answer<unknown>>): Promise<void> {
    const { error, response } = await call;

    if (!response.ok) {
        throw ApiProblem.of(response, error);
    }
}

function cookie(name: string): string | null {
    const prefix = `${name}=`;

    for (const part of document.cookie.split(";")) {
        const trimmed = part.trim();

        if (trimmed.startsWith(prefix)) {
            return decodeURIComponent(trimmed.slice(prefix.length));
        }
    }

    return null;
}
