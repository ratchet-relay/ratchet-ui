import { useEffect, useState } from "react";
import { useLocation, useNavigate } from "react-router";

/**
 * The token of a mail's link (`/#/reset-password?token=...`), read once; then the query leaves the
 * address, so the token is not kept in the history or shown on screen.
 */
export function useLinkToken(): string | null {
    const location = useLocation();
    const navigate = useNavigate();
    const [token] = useState(() => new URLSearchParams(location.search).get("token"));
    useEffect(() => {
        if (location.search !== "") {
            void navigate(location.pathname, { replace: true });
        }
    }, [location.pathname, location.search, navigate]);
    return token === "" ? null : token;
}
