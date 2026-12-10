import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { api, done } from "../api/client";
import { useReboot } from "./useBoot";

/** Signs out: ends the session, forgets every answer, runs boot again. `failed` when it could not. */
export function useSignOut(): { signOut: () => Promise<void>; failed: boolean } {
    const queryClient = useQueryClient();
    const reboot = useReboot();
    const [failed, setFailed] = useState(false);

    async function signOut(): Promise<void> {
        try {
            await done(api.POST("/api/session/logout"));
        } catch {
            setFailed(true);
            return;
        }

        queryClient.clear();
        await reboot();
    }

    return { signOut, failed };
}
