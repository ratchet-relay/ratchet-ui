import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it } from "vitest";
import { UnitField } from "./UnitField";

function Size() {
    const [amount, setAmount] = useState("4");
    const [unit, setUnit] = useState("MB");
    return (
        <>
            <UnitField
                label="Max message size"
                unitLabel="Max message size unit"
                help="Up to 4 MB."
                amount={amount}
                onAmountChange={setAmount}
                unit={unit}
                onUnitChange={setUnit}
                units={[
                    ["KB", "KB"],
                    ["MB", "MB"],
                ]}
            />
            <output>{`${amount} ${unit}`}</output>
        </>
    );
}

describe("UnitField", () => {
    it("takes an amount and its unit, each named", async () => {
        render(<Size />);
        const user = userEvent.setup();

        const amount = screen.getByRole("textbox", { name: "Max message size" });
        expect(amount).toHaveAccessibleDescription("Up to 4 MB.");
        await user.clear(amount);
        await user.type(amount, "640");
        await user.selectOptions(
            screen.getByRole("combobox", { name: "Max message size unit" }),
            "KB",
        );
        expect(screen.getByRole("status")).toHaveTextContent("640 KB");
    });
});
