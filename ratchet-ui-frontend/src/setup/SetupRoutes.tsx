import type { ReactNode } from "react";
import { Navigate, useParams } from "react-router";
import { startPath } from "./screens";
import { Authentication } from "./steps/Authentication";
import { Email } from "./steps/Email";
import { Environment } from "./steps/Environment";
import { FirstAccount } from "./steps/FirstAccount";
import { Later } from "./steps/Later";
import { MasterKey } from "./steps/MasterKey";
import { Requirements } from "./steps/Requirements";
import { Token } from "./steps/Token";
import { useSetupStatus } from "./useSetupStatus";

/** Each screen's page, by its address under `/setup/`. */
const PAGES: Record<string, ReactNode> = {
    requirements: <Requirements />,
    token: <Token />,
    environment: <Environment />,
    "master-key": <MasterKey />,
    authentication: <Authentication />,
    email: <Email />,
    "first-account": <FirstAccount />,
    registration: <Later title="Registration" slice="F2-3" />,
    recovery: <Later title="Recovery" slice="F2-3" />,
    unlock: <Later title="Unlock" slice="F2-3" />,
};

/** `/setup`: where the wizard starts, from the backend's steps. */
export function SetupStart() {
    const status = useSetupStatus().data;
    return status === undefined ? null : <Navigate to={`/setup/${startPath(status)}`} replace />;
}

/** `/setup/:step`: the screen, or the start for an address that names none. */
export function SetupScreen() {
    const step = useParams().step ?? "";
    const page = PAGES[step];
    return page ?? <SetupStart />;
}
