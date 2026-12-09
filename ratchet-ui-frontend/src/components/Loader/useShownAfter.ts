import { useEffect, useState } from "react";

/** How long a wait goes unmarked: a quick answer never flashes a loader. */
export const LOADER_DELAY_MS = 300;

/** False until `ms` have passed since the first render, then true. */
export function useShownAfter(ms: number): boolean {
    const [shown, setShown] = useState(false);
    useEffect(() => {
        const timer = setTimeout(() => {
            setShown(true);
        }, ms);
        return () => {
            clearTimeout(timer);
        };
    }, [ms]);
    return shown;
}
