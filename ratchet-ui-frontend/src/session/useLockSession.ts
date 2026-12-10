import { useMutation } from "@tanstack/react-query";
import { api, done } from "../api/client";
import { describeFailure } from "../components/ErrorState/failure";
import { useToast } from "../components/Toast/Toast";
import { setLocked } from "./lock";

/**
 * Locks the session: the backend drops the user's data key, the user stays signed in. A failure
 * shows as a toast (the lock button and the menu item have no place for it).
 */
export function useLockSession(): { lock: () => void; locking: boolean } {
    const toast = useToast();
    const mutation = useMutation({
        mutationFn: () => done(api.POST("/api/session/lock")),
        onSuccess: () => {
            setLocked(true);
        },
        onError: (error) => {
            toast.error("The session did not lock", describeFailure(error).detail);
        },
    });
    return {
        lock: () => {
            mutation.mutate();
        },
        locking: mutation.isPending,
    };
}
