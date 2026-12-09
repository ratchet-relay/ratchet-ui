import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Ellipsis } from "lucide-react";
import { describe, expect, it } from "vitest";
import { Button, IconButton } from "./Button";

describe("Button", () => {
    it("is a plain button unless a type is given", () => {
        render(<Button>Back</Button>);

        expect(screen.getByRole("button", { name: "Back" })).toHaveAttribute("type", "button");
    });

    it("takes no clicks while busy, and says so", () => {
        render(
            <Button variant="primary" busy>
                Continue
            </Button>,
        );

        const button = screen.getByRole("button", { name: "Continue" });
        expect(button).toBeDisabled();
        expect(button).toHaveAttribute("aria-busy", "true");
    });

    it("stretches to its container's width when block", () => {
        render(<Button block>Sign in</Button>);

        expect(screen.getByRole("button", { name: "Sign in" }).className).toMatch(/block/);
    });
});

describe("IconButton", () => {
    it("is named by its label and shows it as a tooltip on keyboard focus", async () => {
        const user = userEvent.setup();
        render(
            <IconButton label="Actions for prod-eu" size="xsmall">
                <Ellipsis aria-hidden="true" />
            </IconButton>,
        );

        await user.tab();

        expect(screen.getByRole("button", { name: "Actions for prod-eu" })).toHaveFocus();
        expect(await screen.findByRole("tooltip")).toHaveTextContent("Actions for prod-eu");
    });

    it("shows no tooltip when focused from code", () => {
        render(
            <IconButton label="Close">
                <Ellipsis aria-hidden="true" />
            </IconButton>,
        );

        screen.getByRole("button", { name: "Close" }).focus();

        expect(screen.queryByRole("tooltip")).not.toBeInTheDocument();
    });
});
