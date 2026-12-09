import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Tabs } from "./Tabs";

const TABS = [
    { value: "profile", label: "Profile", content: <p>Your name</p> },
    { value: "password", label: "Password", content: <p>Change it</p> },
];

describe("Tabs", () => {
    it("shows the first tab's panel, and another's when chosen", async () => {
        const user = userEvent.setup();
        const onValueChange = vi.fn();
        render(<Tabs label="Account" tabs={TABS} onValueChange={onValueChange} />);

        expect(screen.getByRole("tablist", { name: "Account" })).toBeVisible();
        expect(screen.getByRole("tab", { name: "Profile" })).toHaveAttribute(
            "aria-selected",
            "true",
        );
        expect(screen.getByRole("tabpanel", { name: "Profile" })).toHaveTextContent("Your name");

        await user.click(screen.getByRole("tab", { name: "Password" }));

        expect(screen.getByRole("tabpanel", { name: "Password" })).toHaveTextContent("Change it");
        expect(screen.queryByText("Your name")).toBeNull();
        expect(onValueChange).toHaveBeenCalledWith("password");
    });

    it("moves between tabs by arrow keys", async () => {
        const user = userEvent.setup();
        render(<Tabs label="Account" tabs={TABS} />);

        await user.tab();
        expect(screen.getByRole("tab", { name: "Profile" })).toHaveFocus();
        await user.keyboard("{ArrowRight}");

        expect(screen.getByRole("tab", { name: "Password" })).toHaveFocus();
        expect(screen.getByRole("tab", { name: "Password" })).toHaveAttribute(
            "aria-selected",
            "true",
        );
    });

    it("follows a value the page keeps", () => {
        render(<Tabs label="Account" tabs={TABS} value="password" />);

        expect(screen.getByRole("tab", { name: "Password" })).toHaveAttribute(
            "aria-selected",
            "true",
        );
    });
});
