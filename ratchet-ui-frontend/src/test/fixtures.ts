import type { Session } from "../session/boot";

/** A signed-in, active user; override what a test needs. */
export function session(change: Partial<Session> = {}): Session {
    return {
        id: 7,
        name: "Ada Admin",
        email: "ada@example.com",
        emailVerified: true,
        state: "active",
        localEmail: "ada@example.com",
        methods: [],
        setup: false,
        mustChangePassword: false,
        mustConfirmEmail: false,
        admin: false,
        canAddCluster: false,
        pendingEmail: null,
        unlock: { passkeys: 1, passphrase: false, unlocked: true },
        ...change,
    };
}
