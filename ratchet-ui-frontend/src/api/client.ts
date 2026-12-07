import createClient, { type Middleware } from "openapi-fetch";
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
        if (request.method === "GET" || request.method === "HEAD") {
            return undefined;
        }

        const token = cookie(CSRF_COOKIE);

        if (token !== null) {
            request.headers.set(CSRF_HEADER, token);
        }

        return request;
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
    // Looked up at each call, not kept from now, so a test's fake fetch is used.
    fetch: (request) => globalThis.fetch(request),
});
api.use(csrfAndNoAnswer);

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
