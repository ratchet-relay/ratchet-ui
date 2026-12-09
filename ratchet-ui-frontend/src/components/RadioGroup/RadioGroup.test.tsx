import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it } from "vitest";
import { RadioGroup, type RadioOption } from "./RadioGroup";

const OPTIONS: readonly RadioOption[] = [
    { value: "open", label: "Open", detail: "Anyone with an allowed address can register." },
    { value: "approval", label: "With approval" },
    { value: "closed", label: "Closed" },
];

function Registration() {
    const [value, setValue] = useState<string | null>(null);
    return (
        <RadioGroup label="Registration" options={OPTIONS} value={value} onValueChange={setValue} />
    );
}

describe("RadioGroup", () => {
    it("is a named group of radios, the detail describing its option", () => {
        render(<Registration />);

        expect(screen.getByRole("radiogroup", { name: "Registration" })).toBeVisible();
        expect(screen.getByRole("radio", { name: "Open" })).toHaveAccessibleDescription(
            "Anyone with an allowed address can register.",
        );
        expect(screen.getByRole("radio", { name: "Closed" })).not.toBeChecked();
    });

    it("picks by its label, and the arrow keys move between the options", async () => {
        const user = userEvent.setup();
        render(<Registration />);

        await user.click(screen.getByText("With approval"));
        expect(screen.getByRole("radio", { name: "With approval" })).toBeChecked();

        // The arrows move between the options (browsers pick the one focused; jsdom does not).
        await user.keyboard("{ArrowDown}");
        await waitFor(() => {
            expect(screen.getByRole("radio", { name: "Closed" })).toHaveFocus();
        });
    });
});
