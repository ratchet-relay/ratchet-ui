import { Navigate, Outlet, useLocation } from "react-router";
import { ConfigProblem } from "../routes/ConfigProblem";
import { target } from "../session/boot";
import { useBoot } from "../session/useBoot";

/**
 * Sends every address to where the app's state allows (`boot.ts`'s `target`), else shows it. A
 * configuration problem shows at every address.
 */
export function Gate() {
    const boot = useBoot();
    const location = useLocation();

    if (boot.kind === "blocked") {
        return <ConfigProblem reason={boot.reason} />;
    }

    const to = target(boot, location.pathname, location.search);
    return to === null ? <Outlet /> : <Navigate to={to} replace />;
}
