import { QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { createHashRouter } from "react-router";
import { RouterProvider } from "react-router/dom";
import { reloadWhenCodeIsMissing } from "./app/missingCode";
import { createQueryClient } from "./app/queryClient";
import { routes } from "./app/routes";
import { ToastProvider } from "./components/Toast/Toast";
import { BOOT_KEY } from "./session/boot";
import { UnlockPrompt } from "./session/UnlockPrompt";
import { showTheme, storedTheme } from "./theme/themeChoice";
import "./styles/tokens.css";
import "./styles/base.css";

reloadWhenCodeIsMissing();
// The user's theme before the first render. (No inline script in index.html: the policy allows
// none, so a pinned theme that differs from the system's shows a moment after the page.)
showTheme(storedTheme());

const queryClient = createQueryClient(() => {
    queryClient.removeQueries({ queryKey: BOOT_KEY });
    void router.revalidate();
});
const router = createHashRouter(routes(queryClient));
const root = document.getElementById("root");

if (root === null) {
    throw new Error("index.html has no #root");
}

createRoot(root).render(
    <StrictMode>
        <QueryClientProvider client={queryClient}>
            <ToastProvider>
                <RouterProvider router={router} />
                <UnlockPrompt />
            </ToastProvider>
        </QueryClientProvider>
    </StrictMode>,
);
