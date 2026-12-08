import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { TextField } from "./TextField";

describe("TextField", () => {
    it("ties its label and help to the input", () => {
        render(<TextField label="Host" help="The SMTP server's name." />);

        expect(screen.getByRole("textbox", { name: "Host" })).toHaveAccessibleDescription(
            "The SMTP server's name.",
        );
    });

    it("marks the input invalid with the error as its description", () => {
        render(<TextField label="Host" help="The SMTP server's name." error="Give a host." />);

        const input = screen.getByRole("textbox", { name: "Host" });
        expect(input).toBeInvalid();
        expect(input).toHaveAccessibleDescription("The SMTP server's name. Give a host.");
    });
});
