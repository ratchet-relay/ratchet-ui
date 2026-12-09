import { QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { createHashRouter } from "react-router";
import { RouterProvider } from "react-router/dom";
import { reloadWhenCodeIsMissing } from "./app/missingCode";
import { createQueryClient } from "./app/queryClient";
import { routes } from "./app/routes";
import { BOOT_KEY } from "./session/boot";
import "./styles/tokens.css";
import "./styles/base.css";

reloadWhenCodeIsMissing();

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
            <RouterProvider router={router} />
        </QueryClientProvider>
    </StrictMode>,
);
