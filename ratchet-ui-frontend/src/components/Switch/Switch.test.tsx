import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Switch } from "./Switch";

describe("Switch", () => {
    it("is a labeled switch, described by its line, that reports a change", async () => {
        const user = userEvent.setup();
        const changed = vi.fn();
        render(
            <Switch
                label="Local accounts"
                description="User name and password."
                checked={false}
                onCheckedChange={changed}
            />,
        );
        const toggle = screen.getByRole("switch", { name: "Local accounts" });

        expect(toggle).not.toBeChecked();
        expect(toggle).toHaveAccessibleDescription("User name and password.");
        await user.click(toggle);
        expect(changed).toHaveBeenCalledWith(true);
    });
});
