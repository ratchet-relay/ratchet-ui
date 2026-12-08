import { Notice } from "../components/Notice/Notice";
import { useEnvironment } from "./useEnvironment";

/**
 * The advance warning that passkeys may not work, when this site's certificate is self-signed or
 * issued by a private CA (browsers that do not trust it refuse passkeys). Nothing otherwise.
 */
export function PasskeyWarning() {
    const warnings = useEnvironment().data?.certificate?.warnings ?? [];
    const why = warnings.includes("selfSigned")
        ? "is self-signed"
        : warnings.includes("privateIssuer")
          ? "is issued by a private CA"
          : null;

    if (why === null) {
        return null;
    }

    return (
        <Notice tone="warning" title="Passkeys may not work">
            <p>This site's certificate {why}. Browsers that do not trust it refuse passkeys.</p>
        </Notice>
    );
}
