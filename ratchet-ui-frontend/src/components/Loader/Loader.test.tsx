import { act, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { PageLoader, SectionLoader } from "./Loader";

/** The SVG an image or source shows (Vite inlines small files as data URLs). */
function svgOf(element: Element | null, attribute: string): string {
    return decodeURIComponent(element?.getAttribute(attribute) ?? "");
}

describe("Loader", () => {
    beforeEach(() => {
        vi.useFakeTimers();
    });
    afterEach(() => {
        vi.useRealTimers();
    });

    it("shows nothing for the first 300 ms, then the page loader", () => {
        render(<PageLoader />);

        act(() => {
            vi.advanceTimersByTime(299);
        });

        expect(screen.queryByRole("status")).not.toBeInTheDocument();

        act(() => {
            vi.advanceTimersByTime(1);
        });

        expect(screen.getByRole("status")).toHaveTextContent("Loading");
    });

    it("shows the animated mark, and the still one for reduced motion", () => {
        const { container } = render(<PageLoader />);

        act(() => {
            vi.advanceTimersByTime(300);
        });

        const animated = svgOf(container.querySelector("img"), "src");
        const still = svgOf(container.querySelector("source"), "srcset");
        expect(animated).toContain("#14161B");
        expect(animated).toContain("animateTransform");
        expect(container.querySelector("source")).toHaveAttribute(
            "media",
            "(prefers-reduced-motion: reduce)",
        );
        expect(still).toContain("#14161B");
        expect(still).not.toContain("animateTransform");
    });

    it("follows the dark theme", () => {
        document.documentElement.dataset.theme = "dark";

        try {
            const { container } = render(<PageLoader />);

            act(() => {
                vi.advanceTimersByTime(300);
            });

            expect(svgOf(container.querySelector("img"), "src")).toContain("#E8E6E1");
        } finally {
            delete document.documentElement.dataset.theme;
        }
    });

    it("names what a section loads, after 300 ms", () => {
        render(<SectionLoader label="Loading topics" />);

        expect(screen.queryByRole("status")).not.toBeInTheDocument();

        act(() => {
            vi.advanceTimersByTime(300);
        });

        expect(screen.getByRole("status")).toHaveTextContent("Loading topics");
    });
});
