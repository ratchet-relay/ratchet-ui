import { useEffect } from "react";
import { Navigate, Outlet, useLocation, useNavigation } from "react-router";
import { PageLoader } from "../components/Loader/Loader";
import { ConfigProblem } from "../routes/ConfigProblem";
import { limited, mustUnlock, target } from "../session/boot";
import { dropNext, keptNext } from "../session/next";
import { dropUnlockStep, unlockStepExpected } from "../session/unlockStep";
import { useBoot } from "../session/useBoot";

/**
 * Sends every address to where the app's state allows (`boot.ts`'s `target`), else shows it. A
 * configuration problem shows at every address. While the next page's code loads, the page loader
 * covers the one shown. A path kept across a provider sign-in (`next.ts`) is used once the session
 * can use the app. A sign-in whose keys are still locked ends with the unlock step (`unlockStep.ts`).
 */
export function Gate() {
    const boot = useBoot();
    const location = useLocation();
    const navigation = useNavigation();
    const inApp = boot.kind === "signedIn" && !limited(boot.session);
    const kept = inApp ? keptNext() : null;
    const to = target(boot, location.pathname, location.search, kept, unlockStepExpected());
    // Forgotten once a page of the app shows: the kept one, or another the user went to.
    const shown = inApp && to === null;
    // A session that came unlocked, or has no way to unlock, owes no unlock step.
    const unlocked = inApp && !mustUnlock(boot.session);
    useEffect(() => {
        if (shown) {
            dropNext();
        }
    }, [shown]);
    useEffect(() => {
        if (unlocked) {
            dropUnlockStep();
        }
    }, [unlocked]);

    if (boot.kind === "blocked") {
        return <ConfigProblem reason={boot.reason} />;
    }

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
