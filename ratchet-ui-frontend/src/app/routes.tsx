import type { QueryClient } from "@tanstack/react-query";
import type { RouteObject } from "react-router";
import { Account } from "../account/Account";
import { ConfirmEmail } from "../auth/ConfirmEmail";
import { ForgotPassword } from "../auth/ForgotPassword";
import { Limited } from "../auth/Limited";
import { Register } from "../auth/Register";
import { ResetPassword } from "../auth/ResetPassword";
import { SignIn } from "../auth/SignIn";
import { UnlockStep } from "../auth/UnlockStep";
import { Acls } from "../cluster/Acls";
import { ClusterFrame } from "../cluster/ClusterFrame";
import { Group } from "../cluster/Group";
import { Groups } from "../cluster/Groups";
import { Node } from "../cluster/Node";
import { Nodes } from "../cluster/Nodes";
import { Overview } from "../cluster/Overview";
import { Settings } from "../cluster/Settings";
import { Topic } from "../cluster/Topic";
import { Topics } from "../cluster/Topics";
import { AddCluster } from "../clusters/AddCluster";
import { ClusterPage } from "../clusters/ClusterPage";
import { Clusters, Home } from "../clusters/Clusters";
import { BarePage } from "../layout/BarePage";
import { Shell } from "../layout/Shell";
import { BootError } from "../routes/BootError";
import { Loading } from "../routes/Loading";
import { NotFound } from "../routes/NotFound";
import { Placeholder } from "../routes/Placeholder";
import { BOOT_KEY, fetchBoot, LIMITED_PATH, UNLOCK_PATH, type Boot } from "../session/boot";
import { resetLock, takeUnlockState } from "../session/lock";
import { ROOT_ROUTE } from "../session/useBoot";
import { Gate } from "./Gate";

/** A route that shows a placeholder page until its slice builds it. */
function later(path: string, title: string, slice: string): RouteObject {
    return { path, element: <Placeholder title={title} slice={slice} /> };
}

/**
 * The setup wizard: its own frame, one screen per step. Loaded when first opened, in files of its
 * own: an install runs it once, so the signed-in app never downloads it.
 */
const SETUP_ROUTE: RouteObject = {
    path: "setup",
    lazy: async () => ({ Component: (await import("../setup/SetupWizard")).SetupWizard }),
    children: [
        {
            index: true,
            lazy: async () => ({ Component: (await import("../setup/SetupRoutes")).SetupStart }),
        },
        {
            path: ":step",
            lazy: async () => ({ Component: (await import("../setup/SetupRoutes")).SetupScreen }),
        },
    ],
};

/**
 * The kit sandbox, only in `npm run dev`: beside the root route, so it needs no backend, boot or
 * sign-in. The build makes `import.meta.env.DEV` false, so neither the route nor its page is in it.
 */
const DEV_ROUTES: RouteObject[] = import.meta.env.DEV
    ? [
          {
              path: "/dev/kit",
              lazy: async () => ({ Component: (await import("../dev/KitPage")).KitPage }),
              hydrateFallbackElement: <Loading />,
          },
      ]
    : [];

/** The pages outside the app: recovery, sign-in, its unlock step and a limited session's page. */
const BARE_ROUTES: RouteObject[] = [
    later("recovery", "Recovery", "F8"),
    { path: "sign-in", element: <SignIn /> },
    { path: "register", element: <Register /> },
    { path: "forgot-password", element: <ForgotPassword /> },
    { path: "reset-password", element: <ResetPassword /> },
    { path: "confirm-email", element: <ConfirmEmail /> },
    { path: LIMITED_PATH.slice(1), element: <Limited /> },
    { path: UNLOCK_PATH.slice(1), element: <UnlockStep /> },
];

/** The signed-in app's pages (`f1.md` section 2). */
const SHELL_ROUTES: RouteObject[] = [
    { index: true, element: <Home /> },
    { path: "account", element: <Account /> },
    { path: "account/:tab", element: <Account /> },
    { path: "clusters", element: <Clusters /> },
    { path: "clusters/add", element: <AddCluster /> },
    { path: "clusters/:id", element: <ClusterPage /> },
    { path: "clusters/:id/:tab", element: <ClusterPage /> },
    {
        path: "c/:clusterId",
        element: <ClusterFrame />,
        children: [
            { index: true, element: <Overview /> },
            { path: "nodes", element: <Nodes /> },
            { path: "nodes/:nodeId", element: <Node /> },
            { path: "groups", element: <Groups /> },
            { path: "groups/:name", element: <Group /> },
            { path: "topics", element: <Topics /> },
            { path: "topics/:name", element: <Topic /> },
            { path: "acls", element: <Acls /> },
            { path: "settings", element: <Settings /> },
            later("transactions", "Transactions", "F6"),
        ],
    },
    later("admin/users", "Users", "F7"),
    later("admin/registrations", "Registrations", "F7"),
    later("admin/login-methods", "Login methods", "F7"),
    later("admin/domains", "Domains", "F7"),
    later("admin/settings", "UI settings", "F7"),
    later("admin/smtp", "Email", "F7"),
    later("admin/audit", "Audit log", "F7"),
    { path: "*", element: <NotFound /> },
];

/** Boot, and the session's lock state taken from its answer (none without a session). */
async function boot(): Promise<Boot> {
    const answer = await fetchBoot();

    if (answer.kind === "signedIn") {
        takeUnlockState(answer.session.unlock);
    } else {
        resetLock();
    }

    return answer;
}

/**
 * The route tree. The root route's loader is boot (`f1.md` section 3); {@link Gate} then sends each
 * address to where the app's state allows.
 *
 * @param queryClient holds boot's answer until a problem shows the mode changed
 */
export function routes(queryClient: QueryClient): RouteObject[] {
    return [
        {
            id: ROOT_ROUTE,
            path: "/",
            loader: () =>
                queryClient.query({
                    queryKey: BOOT_KEY,
                    queryFn: boot,
                    staleTime: Infinity,
                    retry: false,
                }),
            element: <Gate />,
            errorElement: <BootError />,
            hydrateFallbackElement: <Loading />,
            children: [
                SETUP_ROUTE,
                { element: <BarePage />, children: BARE_ROUTES },
                { element: <Shell />, children: SHELL_ROUTES },
            ],
        },
        ...DEV_ROUTES,
    ];
}
