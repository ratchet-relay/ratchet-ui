import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it } from "vitest";
import { Checkbox } from "./Checkbox";

function Ready() {
    const [ready, setReady] = useState(false);
    return (
        <Checkbox checked={ready} onCheckedChange={setReady}>
            I have these ready
        </Checkbox>
    );
}

describe("Checkbox", () => {
    it("toggles from its label", async () => {
        const user = userEvent.setup();
        render(<Ready />);
        const box = screen.getByRole("checkbox", { name: "I have these ready" });

        expect(box).not.toBeChecked();

        await user.click(screen.getByText("I have these ready"));

        expect(box).toBeChecked();
    });
});
