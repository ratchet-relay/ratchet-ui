import { act, renderHook } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import {
    chooseTheme,
    resetThemeChoice,
    showTheme,
    storedTheme,
    THEME_KEY,
    useThemeChoice,
} from "./themeChoice";

afterEach(() => {
    window.localStorage.clear();
    delete document.documentElement.dataset.theme;
    resetThemeChoice();
});

describe("storedTheme", () => {
    it.each([
        [null, "system"],
        ["light", "light"],
        ["dark", "dark"],
        ["purple", "system"],
    ])("reads %s as %s", (stored, expected) => {
        if (stored !== null) {
            window.localStorage.setItem(THEME_KEY, stored);
        }

        expect(storedTheme()).toBe(expected);
    });
});

describe("showTheme", () => {
    it("pins light or dark on the page and follows the system otherwise", () => {
        showTheme("dark");
        expect(document.documentElement.dataset.theme).toBe("dark");

        showTheme("system");
        expect(document.documentElement.dataset.theme).toBeUndefined();
    });
});

describe("chooseTheme", () => {
    it("stores the choice, shows it and tells the menu", () => {
        const { result } = renderHook(() => useThemeChoice());
        expect(result.current).toBe("system");

        act(() => {
            chooseTheme("light");
        });

        expect(result.current).toBe("light");
        expect(window.localStorage.getItem(THEME_KEY)).toBe("light");
        expect(document.documentElement.dataset.theme).toBe("light");
    });

    it("forgets the stored choice when the system's is chosen", () => {
        window.localStorage.setItem(THEME_KEY, "dark");

        chooseTheme("system");

        expect(window.localStorage.getItem(THEME_KEY)).toBeNull();
        expect(document.documentElement.dataset.theme).toBeUndefined();
    });
});
