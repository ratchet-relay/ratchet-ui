import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { Tooltip } from "./Tooltip";

describe("Tooltip", () => {
    it("shows on keyboard focus and describes its trigger", async () => {
        const user = userEvent.setup();
        render(
            <Tooltip content="Comes with the audit page">
                <button type="button">Audit</button>
            </Tooltip>,
        );

        await user.tab();

        expect(await screen.findByRole("tooltip")).toHaveTextContent("Comes with the audit page");
        expect(screen.getByRole("button", { name: "Audit" })).toHaveAccessibleDescription(
            "Comes with the audit page",
        );
    });

    it("shows from code, with no hover", () => {
        render(
            <Tooltip content="Copied" open>
                <button type="button">Copy</button>
            </Tooltip>,
        );

        expect(screen.getByRole("tooltip")).toHaveTextContent("Copied");
    });
});
