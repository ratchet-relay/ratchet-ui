import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { COPY_RESULT_MS } from "../CopyButton/CopyButton";
import { Copyable } from "./Copyable";

const FINGERPRINT = "SHA256:4f:2a:9c";

afterEach(() => {
    vi.useRealTimers();
});

describe("Copyable", () => {
    it("copies its value and says so for a moment", async () => {
        vi.useFakeTimers({ shouldAdvanceTime: true });
        const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime.bind(vi) });
        render(<Copyable value={FINGERPRINT} what="fingerprint" />);

        await user.click(screen.getByRole("button", { name: "Copy the fingerprint" }));

        expect(await navigator.clipboard.readText()).toBe(FINGERPRINT);
        expect(screen.getByRole("button", { name: "Copied the fingerprint" })).toBeVisible();
        expect(screen.getByRole("status")).toHaveTextContent("Copied");

        act(() => {
            vi.advanceTimersByTime(COPY_RESULT_MS);
        });
        expect(screen.getByRole("button", { name: "Copy the fingerprint" })).toBeVisible();
        expect(screen.getByRole("status")).toHaveTextContent("");
    });

    it("selects the value to copy by hand when the browser refuses the clipboard", async () => {
        const user = userEvent.setup();
        render(<Copyable value={FINGERPRINT} what="fingerprint" />);
        vi.spyOn(navigator.clipboard, "writeText").mockRejectedValue(new Error("denied"));

        await user.click(screen.getByRole("button", { name: "Copy the fingerprint" }));

        expect(
            await screen.findByRole("button", { name: "Couldn't copy the fingerprint" }),
        ).toBeVisible();
        expect(screen.getByRole("status")).toHaveTextContent(
            /^Couldn't copy: the text is selected, press (Ctrl\+C|⌘C)$/,
        );
        expect(window.getSelection()?.toString()).toBe(FINGERPRINT);
    });
});
