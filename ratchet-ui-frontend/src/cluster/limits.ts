import { size } from "./format";
import { useSettings, type Me } from "./queries";
import { mayRead } from "./rights";

/**
 * The cluster's max frame size, the largest message any topic may allow; undefined while unread,
 * or where the certificate may not read the cluster settings (nothing is called then).
 */
export function useMaxFrameBytes(id: number, me: Me, enabled: boolean): number | undefined {
    const settings = useSettings(id, enabled && me.rightsKnown && mayRead(me, "settings"));
    return settings.data?.maxFrameBytes;
}

/** The max message size's help: the cluster's limit when known, and what empty means. */
export function maxMessageHelp(
    maxFrameBytes: number | undefined,
    empty = true,
): string | undefined {
    const limit =
        maxFrameBytes === undefined
            ? ""
            : `Up to the cluster's max frame size, ${size(maxFrameBytes)}.`;
    const blank = empty ? "Empty for the server's default." : "";
    const help = `${limit} ${blank}`.trim();
    return help === "" ? undefined : help;
}
