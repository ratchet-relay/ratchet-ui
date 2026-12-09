import type { ReactNode } from "react";
import { Navigate, useParams } from "react-router";
import { startPath } from "./screens";
import { Authentication } from "./steps/Authentication";
import { Email } from "./steps/Email";
import { Environment } from "./steps/Environment";
import { FirstAccount } from "./steps/FirstAccount";
import { MasterKey } from "./steps/MasterKey";
import { Recovery } from "./steps/Recovery";
import { Registration } from "./steps/Registration";
import { Requirements } from "./steps/Requirements";
import { Token } from "./steps/Token";
import { Unlock } from "./steps/Unlock";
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
    registration: <Registration />,
    recovery: <Recovery />,
    unlock: <Unlock />,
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
