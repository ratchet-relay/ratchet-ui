import { useSyncExternalStore } from "react";

/** The user's theme: the system's, or one pinned. */
export type ThemeChoice = "system" | "light" | "dark";

/** Where the choice is kept, per browser. */
export const THEME_KEY = "ratchet-ui.theme";

const listeners = new Set<() => void>();

/** The stored choice; `system` when none is stored, or storage cannot be read. */
export function storedTheme(): ThemeChoice {
    try {
        const value = window.localStorage.getItem(THEME_KEY);
        return value === "light" || value === "dark" ? value : "system";
    } catch {
        return "system";
    }
}

/**
 * Shows a choice: `data-theme` on `<html>` pins light or dark (the tokens follow it), and none
 * follows the system.
 */
export function showTheme(choice: ThemeChoice): void {
    const root = document.documentElement;

    if (choice === "system") {
        delete root.dataset.theme;
    } else {
        root.dataset.theme = choice;
    }
}

/** Stores a choice and shows it. A browser that refuses storage still shows it for this page. */
export function chooseTheme(choice: ThemeChoice): void {
    try {
        if (choice === "system") {
            window.localStorage.removeItem(THEME_KEY);
        } else {
            window.localStorage.setItem(THEME_KEY, choice);
        }
    } catch {
        // Storage is off: the choice lasts until the page reloads.
    }

    current = choice;
    showTheme(choice);
    listeners.forEach((listener) => {
        listener();
    });
}

let current: ThemeChoice | null = null;

function subscribe(listener: () => void): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
}

function snapshot(): ThemeChoice {
    current ??= storedTheme();
    return current;
}

/** The user's choice now, for the user menu. */
export function useThemeChoice(): ThemeChoice {
    return useSyncExternalStore(subscribe, snapshot);
}

/** Forgets the choice read so far: tests start each from storage. */
export function resetThemeChoice(): void {
    current = null;
}
