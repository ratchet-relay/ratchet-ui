import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { ApiProblem } from "../../api/problem";
import { ErrorState } from "./ErrorState";

describe("ErrorState", () => {
    it("shows the backend's problem: title, detail and reason", () => {
        const problem = new ApiProblem({
            status: 500,
            title: "Something failed on the server",
            detail: "The request could not be completed.",
            reason: "serverError",
        });
        render(<ErrorState error={problem} onRetry={() => undefined} />);

        const alert = screen.getByRole("alert");
        expect(alert).toHaveTextContent("Something failed on the server");
        expect(alert).toHaveTextContent("The request could not be completed.");
        expect(alert).toHaveTextContent("serverError");
    });

    it("says Ratchet UI could not be reached when no problem came back", () => {
        render(
            <ErrorState
                error={ApiProblem.noAnswer(new TypeError("fetch failed"))}
                onRetry={() => undefined}
            />,
        );

        expect(screen.getByRole("alert")).toHaveTextContent("Could not reach Ratchet UI");
        expect(screen.queryByText("The server cannot be reached.")).not.toBeInTheDocument();
    });

    it("treats an answer that is not a problem (a proxy's page) as unreachable", () => {
        render(
            <ErrorState
                error={new ApiProblem({ status: 502, title: "Bad Gateway" })}
                onRetry={() => undefined}
            />,
        );

        expect(screen.getByRole("alert")).toHaveTextContent("Could not reach Ratchet UI");
    });

    it("runs the load again on Try again, and takes no clicks while it runs", async () => {
        const user = userEvent.setup();
        const retry = vi.fn();
        const { rerender } = render(<ErrorState error={new Error("boom")} onRetry={retry} />);

        await user.click(screen.getByRole("button", { name: "Try again" }));
        rerender(<ErrorState error={new Error("boom")} onRetry={retry} retrying />);

        expect(retry).toHaveBeenCalledOnce();
        expect(screen.getByRole("button", { name: "Try again" })).toBeDisabled();
    });
});
