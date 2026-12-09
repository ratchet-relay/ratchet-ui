import { act, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ToastProvider, useToast } from "./Toast";

/** Two buttons that show a toast each, as a page's writes would. */
function Writes() {
    const toast = useToast();
    return (
        <>
            <button
                type="button"
                onClick={() => {
                    toast.success("Topic created", "orders.eu.returns on prod-eu.");
                }}
            >
                Create
            </button>
            <button
                type="button"
                onClick={() => {
                    toast.error("The cluster is busy", "Nothing was changed.");
                }}
            >
                Publish
            </button>
        </>
    );
}

function renderWrites() {
    render(
        <ToastProvider>
            <Writes />
        </ToastProvider>,
    );
}

describe("Toast", () => {
    afterEach(() => {
        vi.useRealTimers();
    });

    it("shows a success with its detail and closes it after 5 seconds", () => {
        vi.useFakeTimers();
        renderWrites();

        act(() => {
            screen.getByRole("button", { name: "Create" }).click();
        });

        expect(screen.getByText("Topic created")).toBeInTheDocument();
        expect(screen.getByText("orders.eu.returns on prod-eu.")).toBeInTheDocument();

        act(() => {
            vi.advanceTimersByTime(5000);
        });

        expect(screen.queryByText("Topic created")).not.toBeInTheDocument();
    });

    it("keeps an error for 10 seconds", () => {
        vi.useFakeTimers();
        renderWrites();

        act(() => {
            screen.getByRole("button", { name: "Publish" }).click();
        });
        act(() => {
            vi.advanceTimersByTime(9000);
        });

        expect(screen.getByText("The cluster is busy")).toBeInTheDocument();

        act(() => {
            vi.advanceTimersByTime(1000);
        });

        expect(screen.queryByText("The cluster is busy")).not.toBeInTheDocument();
    });

    it("closes a toast when it is dismissed", async () => {
        renderWrites();

        await userEvent.click(screen.getByRole("button", { name: "Publish" }));
        await userEvent.click(screen.getByRole("button", { name: "Dismiss" }));

        expect(screen.queryByText("The cluster is busy")).not.toBeInTheDocument();
    });

    it("stacks toasts, newest last", async () => {
        renderWrites();

        await userEvent.click(screen.getByRole("button", { name: "Create" }));
        await userEvent.click(screen.getByRole("button", { name: "Publish" }));

        const toasts = within(screen.getByRole("region")).getAllByRole("listitem");
        expect(toasts).toHaveLength(2);
        expect(toasts[0]).toHaveTextContent("Topic created");
        expect(toasts[1]).toHaveTextContent("The cluster is busy");
    });

    it("refuses a page outside the provider", () => {
        vi.spyOn(console, "error").mockImplementation(() => undefined);

        expect(() => render(<Writes />)).toThrow("useToast outside a ToastProvider");
    });
});
