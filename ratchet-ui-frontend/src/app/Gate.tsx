import { Navigate, Outlet, useLocation, useNavigation } from "react-router";
import { PageLoader } from "../components/Loader/Loader";
import { ConfigProblem } from "../routes/ConfigProblem";
import { target } from "../session/boot";
import { useBoot } from "../session/useBoot";

/**
 * Sends every address to where the app's state allows (`boot.ts`'s `target`), else shows it. A
 * configuration problem shows at every address. While the next page's code loads, the page loader
 * covers the one shown.
 */
export function Gate() {
    const boot = useBoot();
    const location = useLocation();
    const navigation = useNavigation();

    if (boot.kind === "blocked") {
        return <ConfigProblem reason={boot.reason} />;
    }

    const to = target(boot, location.pathname, location.search);

    if (to !== null) {
        return <Navigate to={to} replace />;
    }

    return (
        <>
            <Outlet />
            {navigation.state === "loading" && <PageLoader />}
        </>
    );
}
