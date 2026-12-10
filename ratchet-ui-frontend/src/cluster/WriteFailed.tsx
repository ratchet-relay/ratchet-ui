import { useEffect } from "react";
import { ApiProblem } from "../api/problem";
import { Button } from "../components/Button/Button";
import { Notice } from "../components/Notice/Notice";
import { Failed } from "../clusters/Failed";
import { useClusterView } from "./ClusterFrame";
import { useRightsChanged } from "./queries";
import styles from "./cluster.module.css";

interface WriteFailedProps {
    /** What the write threw. */
    error: unknown;
    /** Reads what the write changes again: offered when someone else changed it first. */
    onReload?: () => void;
}

/**
 * Why a write to the cluster failed, in the dialog or form that made it (`f1.md` section 18): a
 * stale version with Reload, a denial in the certificate's words (reading the rights again when the
 * denial changed them), a node without the extension, else the problem's title and detail.
 */
export function WriteFailed({ error, onReload }: WriteFailedProps) {
    const { cluster } = useClusterView();
    const rightsChanged = useRightsChanged(cluster.id);
    const problem = error instanceof ApiProblem ? error : null;
    const changed = problem?.is("denied") === true && problem.body.rightsChanged === true;

    useEffect(() => {
        if (changed) {
            void rightsChanged();
        }
    }, [changed, rightsChanged]);

    if (problem?.is("staleVersion") === true) {
        return (
            <Notice tone="warning" title="Changed by someone else since you opened it" live>
                <div className={styles.stack}>
                    <p className={styles.plain}>
                        Reload to see what it holds now, then make your change again.
                    </p>
                    {onReload !== undefined && (
                        <div>
                            <Button small onClick={onReload}>
                                Reload
                            </Button>
                        </div>
                    )}
                </div>
            </Notice>
        );
    }

    if (problem?.is("denied") === true) {
        return (
            <Notice tone="danger" title="Your certificate may not do this" live>
                {problem.body.detail}
            </Notice>
        );
    }

    if (problem?.body.code === "EXT_MISSING") {
        return (
            <Notice tone="danger" title="A node lacks this extension" live>
                {problem.body.detail}
            </Notice>
        );
    }

    return <Failed error={error} />;
}
