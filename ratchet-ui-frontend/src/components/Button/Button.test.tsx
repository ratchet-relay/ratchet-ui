import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Button } from "./Button";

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
});
