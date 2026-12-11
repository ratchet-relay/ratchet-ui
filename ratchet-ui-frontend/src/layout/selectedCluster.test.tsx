import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { backend, CONNECTED, connected, detail, item, noRights, rights } from "../test/clusters";
import { session } from "../test/fixtures";
import { server } from "../test/server";
import { renderApp } from "../test/setupApp";
import { selectedClusterKey } from "./selectedCluster";

/** The key of the test user's chosen cluster (`session()` is user 7). */
const KEY = selectedClusterKey(7);

function navigation() {
    return within(screen.getByRole("navigation", { name: "Main" }));
}

describe("the chosen cluster", () => {
    it("stays chosen on the pages outside it", async () => {
        connected(noRights());
        const user = userEvent.setup();
        const router = renderApp("/c/1");

        expect(
            (
                await screen.findAllByText(
                    "Your certificate cannot read the cluster's health here.",
                )
            )[0],
        ).toBeVisible();
        await user.click(navigation().getByRole("link", { name: "Clusters" }));

        expect(router.state.location.pathname).toBe("/clusters");
        expect(await screen.findByRole("button", { name: /^prod-eu/ })).toBeVisible();
        expect(navigation().getByRole("link", { name: "Topics" })).toHaveAttribute(
            "href",
            "/c/1/topics",
        );
        expect(screen.getByRole("region", { name: "Your access to prod-eu" })).toBeVisible();
        expect(window.localStorage.getItem(KEY)).toBe("1");
    });

    it("is forgotten once the user no longer holds a certificate for it", async () => {
        window.localStorage.setItem(KEY, "1");
        backend(session(), [item(1, "prod-eu")]);
        renderApp("/clusters");

        await waitFor(() => {
            expect(window.localStorage.getItem(KEY)).toBeNull();
        });
        expect(screen.getByRole("button", { name: /Choose a cluster/ })).toBeVisible();
        expect(navigation().queryByRole("link", { name: "Topics" })).toBeNull();
    });

    it("is not another user's in the same browser", async () => {
        window.localStorage.setItem(KEY, "1");
        backend(session({ id: 8 }), [item(1, "prod-eu", CONNECTED)]);
        renderApp("/clusters");

        expect(await screen.findByRole("button", { name: /Choose a cluster/ })).toBeVisible();
        expect(navigation().queryByRole("link", { name: "Topics" })).toBeNull();
        expect(window.localStorage.getItem(KEY)).toBe("1");
    });

    it("is kept when the user opens a cluster that is not one of theirs", async () => {
        window.localStorage.setItem(KEY, "1");
        backend(session(), [item(1, "prod-eu", CONNECTED), item(2, "payments-eu")]);
        // The rights behind the chosen cluster's menu.
        server.use(http.get("/api/clusters/1/me", () => HttpResponse.json(rights())));
        const user = userEvent.setup();
        renderApp("/c/2");

        expect(await screen.findByText(/You're not connected to payments-eu/)).toBeVisible();
        await user.click(navigation().getByRole("link", { name: "Clusters" }));

        expect(await screen.findByRole("button", { name: /^prod-eu/ })).toBeVisible();
        expect(navigation().getByRole("link", { name: "Topics" })).toHaveAttribute(
            "href",
            "/c/1/topics",
        );
        expect(window.localStorage.getItem(KEY)).toBe("1");
    });

    it("is the first page's cluster while it is usable", async () => {
        window.localStorage.setItem(KEY, "3");
        const state = backend(session(), [
            item(1, "prod-eu", CONNECTED),
            item(3, "staging", CONNECTED),
        ]);
        state.details[3] = detail(3, "staging");
        server.use(
            http.get("/api/clusters/3/me", () => HttpResponse.json(noRights())),
            http.get("/api/clusters/3/acls", () =>
                HttpResponse.json({ version: 87, view: "own", rules: [] }),
            ),
        );
        const router = renderApp("/");

        expect(await screen.findByRole("heading", { name: "Overview" })).toBeVisible();
        expect(router.state.location.pathname).toBe("/c/3");
    });
});
