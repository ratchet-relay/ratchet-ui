import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { CodeBlock, CodeSlot } from "./CodeBlock";

describe("a code block with a copy button", () => {
    it("copies its text from the button inside it", async () => {
        const user = userEvent.setup();
        render(
            <CodeBlock copy={{ text: "https://ratchet.example/cb", what: "redirect URI" }}>
                https://ratchet.example/cb
            </CodeBlock>,
        );

        await user.click(screen.getByRole("button", { name: "Copy the redirect URI" }));

        expect(await navigator.clipboard.readText()).toBe("https://ratchet.example/cb");
        expect(screen.getByRole("button", { name: "Copied the redirect URI" })).toBeVisible();
    });

    it("offers no copy while a part is still to fill in", () => {
        render(
            <CodeBlock copy={{ text: null, what: "redirect URI" }}>
                https://ratchet.example/<CodeSlot>name</CodeSlot>
            </CodeBlock>,
        );

        expect(screen.getByRole("button", { name: "Copy the redirect URI" })).toBeDisabled();
    });
});
