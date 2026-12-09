import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { TextArea } from "./TextArea";

describe("TextArea", () => {
    it("ties its label, help and error to the text area", () => {
        render(
            <TextArea label="Certificate" help="The PEM block." error="Not a PEM certificate." />,
        );

        const area = screen.getByRole("textbox", { name: "Certificate" });
        expect(area).toBeInvalid();
        expect(area).toHaveAccessibleDescription("The PEM block. Not a PEM certificate.");
    });

    it("takes several lines, and checks no spelling in code", async () => {
        const user = userEvent.setup();
        render(<TextArea label="Certificate" />);

        const area = screen.getByRole("textbox", { name: "Certificate" });
        await user.type(area, "-----BEGIN CERTIFICATE-----{Enter}MIIB");

        expect(area).toHaveValue("-----BEGIN CERTIFICATE-----\nMIIB");
        expect(area).toHaveAttribute("spellcheck", "false");
    });
});
