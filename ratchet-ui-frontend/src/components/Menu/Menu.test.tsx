import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { describe, expect, it, vi } from "vitest";
import { Button } from "../Button/Button";
import { ConfirmDialog } from "../ConfirmDialog/ConfirmDialog";
import { Menu, MenuItem, MenuLabel, MenuLink, MenuSeparator, RowMenu } from "./Menu";

/** A row menu whose danger item opens a confirm, as a page would. */
function RemoveFromMenu() {
    const [open, setOpen] = useState(false);
    return (
        <>
            <RowMenu name="prod-eu">
                <MenuItem
                    danger
                    onSelect={() => {
                        setOpen(true);
                    }}
                >
                    Remove cluster
                </MenuItem>
            </RowMenu>
            <ConfirmDialog
                open={open}
                onOpenChange={setOpen}
                title="Remove prod-eu?"
                description="Ratchet UI forgets it."
                confirmLabel="Remove cluster"
                onConfirm={() => undefined}
            />
        </>
    );
}

describe("Menu", () => {
    it("lists labels, notes and items, and runs the chosen one", async () => {
        const user = userEvent.setup();
        const alter = vi.fn();
        render(
            <Menu trigger={<Button>Actions</Button>}>
                <MenuLabel>orders.eu</MenuLabel>
                <MenuItem onSelect={alter} note="Retention and limits">
                    Alter
                </MenuItem>
                <MenuItem onSelect={() => undefined} disabled>
                    Extensions
                </MenuItem>
                <MenuSeparator />
                <MenuItem danger onSelect={() => undefined}>
                    Drop topic
                </MenuItem>
            </Menu>,
        );

        await user.click(screen.getByRole("button", { name: "Actions" }));

        expect(await screen.findByText("orders.eu")).toBeVisible();
        expect(screen.getByRole("menuitem", { name: "Extensions" })).toHaveAttribute(
            "aria-disabled",
            "true",
        );
        expect(screen.getByRole("separator")).toBeInTheDocument();
        await user.click(screen.getByRole("menuitem", { name: /Alter/ }));

        await vi.waitFor(() => {
            expect(alter).toHaveBeenCalledOnce();
        });
        expect(screen.queryByRole("menu")).toBeNull();
    });

    it("opens a page from a link item", async () => {
        const user = userEvent.setup();
        const router = createMemoryRouter([
            {
                path: "/",
                element: (
                    <Menu trigger={<Button>Actions</Button>}>
                        <MenuLink to="/c/1">Open</MenuLink>
                    </Menu>
                ),
            },
            { path: "/c/1", element: <p>Cluster page</p> },
        ]);
        render(<RouterProvider router={router} />);

        await user.click(screen.getByRole("button", { name: "Actions" }));
        await user.click(await screen.findByRole("menuitem", { name: "Open" }));

        expect(await screen.findByText("Cluster page")).toBeVisible();
    });

    it("gives focus back to the row's button when a dialog its item opened closes", async () => {
        const user = userEvent.setup();
        render(<RemoveFromMenu />);
        const button = screen.getByRole("button", { name: "Actions for prod-eu" });

        await user.click(button);
        await user.click(await screen.findByRole("menuitem", { name: "Remove cluster" }));

        expect(await screen.findByRole("alertdialog", { name: "Remove prod-eu?" })).toBeVisible();
        await user.keyboard("{Escape}");

        await vi.waitFor(() => {
            expect(button).toHaveFocus();
        });
    });
});
