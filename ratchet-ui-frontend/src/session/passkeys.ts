import { api, read } from "../api/client";
import type { components } from "../api/schema.gen";
import { create, get, type OptionsJson } from "../webauthn/webauthn";

export type Passkey = components["schemas"]["PasskeyResponse"];

/**
 * Adds a passkey in the backend's two ceremonies: the browser makes it, then uses it once so its
 * PRF output wraps the data key. Its `unlocks` says whether it unlocks (an authenticator without
 * PRF gives a passkey that only signs in). When the user has a way to unlock and the session is
 * locked, the first call meets a 423: the API client asks for the unlock, then goes on.
 *
 * @param label the passkey's name, 1 to 100 characters
 */
export async function enrollPasskey(label: string): Promise<Passkey> {
    const options = await read(api.POST("/api/session/passkeys/options", { body: { label } }));
    const made = await create(options.publicKey as OptionsJson);
    const registered = await read(
        api.POST("/api/session/passkeys", { body: { credential: made.credential, prf: null } }),
    );
    const used = await get(registered.publicKey as OptionsJson);
    return read(
        api.POST("/api/session/passkeys/{id}/prf", {
            params: { path: { id: registered.id } },
            body: { credential: used.credential, prf: used.prf },
        }),
    );
}
