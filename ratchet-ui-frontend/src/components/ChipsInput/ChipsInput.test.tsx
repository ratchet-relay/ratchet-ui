import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it } from "vitest";
import { ChipsInput } from "./ChipsInput";

function Domains({ start }: { start: string[] }) {
    const [values, setValues] = useState(start);
    return (
        <ChipsInput
            label="Domains"
            values={values}
            onChange={setValues}
            placeholder="Add a domain"
            normalize={(entry) => entry.toLowerCase()}
        />
    );
}

describe("ChipsInput", () => {
    it("adds on Enter, on a comma and on leaving the field, each once", async () => {
        const user = userEvent.setup();
        render(<Domains start={[]} />);
        const input = screen.getByLabelText("Domains");

        await user.type(input, "A.example{Enter}b.example,a.example{Enter}c.example");
        await user.tab();

        const chips = screen.getAllByRole("button", { name: /^Remove / });
        expect(chips.map((c) => c.getAttribute("aria-label"))).toEqual([
            "Remove a.example",
            "Remove b.example",
            "Remove c.example",
        ]);
        expect(input).toHaveValue("");
    });

    it("removes a chip with its button", async () => {
        const user = userEvent.setup();
        render(<Domains start={["a.example", "b.example"]} />);

        await user.click(screen.getByRole("button", { name: "Remove a.example" }));

        expect(screen.queryByText("a.example")).toBeNull();
        expect(screen.getByText("b.example")).toBeVisible();
    });
});
