import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState, type ComponentProps } from "react";
import { describe, expect, it, vi } from "vitest";
import { ApiProblem } from "../../api/problem";
import { ConfirmDialog } from "./ConfirmDialog";

type Props = Partial<ComponentProps<typeof ConfirmDialog>>;

/** A button that opens the confirm, as a page's danger zone would. */
function Drop(props: Props) {
    const [open, setOpen] = useState(false);
    return (
        <>
            <button
                type="button"
                onClick={() => {
                    setOpen(true);
                }}
            >
                Drop this topic
            </button>
            <ConfirmDialog
                open={open}
                onOpenChange={setOpen}
                title="Drop orders.eu?"
                description="Readers and writers lose it at once."
                confirmLabel="Drop topic"
                onConfirm={() => undefined}
                {...props}
            >
                <p>18,402,331 messages</p>
            </ConfirmDialog>
        </>
    );
}

async function open(props: Props = {}) {
    const user = userEvent.setup();
    render(<Drop {...props} />);
    await user.click(screen.getByRole("button", { name: "Drop this topic" }));
    await screen.findByRole("alertdialog");
    return user;
}

describe("ConfirmDialog", () => {
    it("asks with its title, line and impact, focus on Cancel", async () => {
        await open();
        const dialog = screen.getByRole("alertdialog", { name: "Drop orders.eu?" });

        expect(dialog).toHaveAccessibleDescription("Readers and writers lose it at once.");
        expect(screen.getByText("18,402,331 messages")).toBeVisible();
        expect(screen.getByRole("button", { name: "Cancel" })).toHaveFocus();
        expect(screen.getByRole("button", { name: "Drop topic" })).toBeEnabled();
    });

    it("confirms with the danger button", async () => {
        const onConfirm = vi.fn();
        const user = await open({ onConfirm });

        await user.click(screen.getByRole("button", { name: "Drop topic" }));

        expect(onConfirm).toHaveBeenCalledOnce();
    });

    it("cancels by Cancel, the close button or Escape, and gives focus back", async () => {
        const user = await open();

        await user.click(screen.getByRole("button", { name: "Cancel" }));
        expect(screen.queryByRole("alertdialog")).toBeNull();
        expect(screen.getByRole("button", { name: "Drop this topic" })).toHaveFocus();

        await user.click(screen.getByRole("button", { name: "Drop this topic" }));
        await user.click(await screen.findByRole("button", { name: "Close" }));
        expect(screen.queryByRole("alertdialog")).toBeNull();

        await user.click(screen.getByRole("button", { name: "Drop this topic" }));
        await screen.findByRole("alertdialog");
        await user.keyboard("{Escape}");
        expect(screen.queryByRole("alertdialog")).toBeNull();
    });

    it("keeps the danger button off until the name is typed exactly, focus on the field", async () => {
        const user = await open({ typed: "orders.eu" });
        const field = screen.getByLabelText("Type orders.eu to confirm");
        const drop = screen.getByRole("button", { name: "Drop topic" });

        expect(field).toHaveFocus();
        expect(drop).toBeDisabled();
        await user.type(field, "orders.EU");
        expect(drop).toBeDisabled();
        await user.clear(field);
        await user.type(field, "orders.eu");
        expect(drop).toBeEnabled();
    });

    it("starts the typed text empty each time it opens", async () => {
        const user = await open({ typed: "orders.eu" });

        await user.type(screen.getByLabelText("Type orders.eu to confirm"), "orders.eu");
        await user.keyboard("{Escape}");
        await user.click(screen.getByRole("button", { name: "Drop this topic" }));

        expect(await screen.findByLabelText("Type orders.eu to confirm")).toHaveValue("");
    });

    it("stays open while the call runs: busy, and nothing cancels", async () => {
        const user = await open({ busy: true });

        expect(screen.getByRole("button", { name: "Drop topic" })).toBeDisabled();
        expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
        await user.keyboard("{Escape}");
        await user.click(screen.getByRole("button", { name: "Close" }));

        expect(screen.getByRole("alertdialog")).toBeVisible();
    });

    it("tells a refusal inside the dialog", async () => {
        const error = new ApiProblem({
            status: 409,
            title: "The topic changed",
            detail: "Close and look again.",
            reason: "staleVersion",
        });
        await open({ error });

        expect(screen.getByRole("alert")).toHaveTextContent("The topic changed");
        expect(screen.getByRole("alert")).toHaveTextContent("Close and look again.");
    });
});
