import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Notice } from "./Notice";

describe("Notice", () => {
    it("announces a refusal as an alert and a result as a status", () => {
        render(
            <>
                <Notice tone="danger" title="Too many tries" live />
                <Notice tone="success" title="Sent" live />
                <Notice tone="info" title="Next: add the first cluster" />
            </>,
        );

        expect(screen.getByRole("alert")).toHaveTextContent("Too many tries");
        expect(screen.getByRole("status")).toHaveTextContent("Sent");
        expect(screen.getByText("Next: add the first cluster")).toBeVisible();
    });
});
