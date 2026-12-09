import { render, screen } from "@testing-library/react";
import { Server } from "lucide-react";
import { describe, expect, it } from "vitest";
import { Button } from "../Button/Button";
import { EmptyState } from "./EmptyState";

describe("EmptyState", () => {
    it("names a page's empty state as a second-level heading, with its action", () => {
        render(
            <EmptyState
                size="page"
                icon={Server}
                title="Add your first cluster"
                text="A certificate with admin on * there makes you an admin."
                action={<Button variant="primary">Add cluster</Button>}
            />,
        );

        expect(
            screen.getByRole("heading", { level: 2, name: "Add your first cluster" }),
        ).toBeInTheDocument();
        expect(screen.getByText(/makes you an admin/)).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "Add cluster" })).toBeInTheDocument();
    });

    it("names a section's empty state as a third-level heading", () => {
        render(<EmptyState title="No topics you can see" />);

        expect(
            screen.getByRole("heading", { level: 3, name: "No topics you can see" }),
        ).toBeInTheDocument();
        expect(screen.queryByRole("button")).not.toBeInTheDocument();
    });
});
