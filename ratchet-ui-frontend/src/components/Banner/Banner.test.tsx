import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Banner } from "./Banner";

describe("Banner", () => {
    it("announces danger at once and the rest politely", () => {
        render(
            <>
                <Banner tone="danger">Expired</Banner>
                <Banner tone="warning">Expires soon</Banner>
            </>,
        );

        expect(screen.getByRole("alert")).toHaveTextContent("Expired");
        expect(screen.getByRole("status")).toHaveTextContent("Expires soon");
    });

    it("shows its action at the end", () => {
        render(
            <Banner tone="info" action={<button type="button">Unlock</button>}>
                Locked
            </Banner>,
        );

        expect(screen.getByRole("button", { name: "Unlock" })).toBeInTheDocument();
    });
});
