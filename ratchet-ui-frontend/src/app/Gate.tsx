import { Navigate, Outlet, useLocation } from "react-router";
import { target } from "../session/boot";
import { useBoot } from "../session/useBoot";

/** Sends every address to where the app's state allows (`boot.ts`'s `target`), else shows it. */
export function Gate() {
    const boot = useBoot();
    const location = useLocation();
    const to = target(boot, location.pathname, location.search);
    return to === null ? <Outlet /> : <Navigate to={to} replace />;
}
