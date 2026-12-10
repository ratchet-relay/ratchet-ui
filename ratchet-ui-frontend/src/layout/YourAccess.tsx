import { RefreshCw } from "lucide-react";
import { Link } from "react-router";
import { day, moment } from "../account/dates";
import { useRefreshMe, useMe } from "../cluster/queries";
import { rightsLine } from "../cluster/rights";
import { useClusters, type ClusterItem } from "../clusters/queries";
import { accessOf } from "../clusters/status";
import { IconButton } from "../components/Button/Button";
import styles from "./YourAccess.module.css";

/**
 * The sidebar's Your access box while in a cluster (`f1.md` section 17; the access idea's box, in
 * place of health): the user's identity there, until when it is valid, what it may do as last
 * read, and the way to their certificate. Only a usable certificate reads the rights.
 */
export function YourAccess({ clusterId }: { clusterId: number }) {
    const clusters = useClusters();
    const cluster = clusters.data?.find((c) => c.id === clusterId);

    if (cluster === undefined) {
        return null;
    }

    return (
        <section className={styles.box} aria-label={`Your access to ${cluster.name}`}>
            <h2 className={styles.title}>Your access to {cluster.name}</h2>
            <Body cluster={cluster} />
            <Link className={styles.link} to={`/clusters/${String(cluster.id)}/certificate`}>
                Your certificate
            </Link>
        </section>
    );
}

function Body({ cluster }: { cluster: ClusterItem }) {
    const access = accessOf(cluster);

    switch (access.kind) {
        case "pending":
            return <p className={styles.line}>Being set up</p>;
        case "notConnected":
            return <p className={styles.line}>Not connected</p>;
        case "expired":
            return (
                <p className={`${styles.line} ${styles.danger}`}>Expired {day(access.notAfter)}</p>
            );
        case "connected":
            return <Rights cluster={cluster} notAfter={access.notAfter} />;
    }
}

function Rights({ cluster, notAfter }: { cluster: ClusterItem; notAfter: string }) {
    const me = useMe(cluster.id);
    const { refresh, refreshing } = useRefreshMe(cluster.id);
    return (
        <>
            {me.isSuccess && <p className={styles.principal}>{me.data.principal}</p>}
            <p className={styles.line}>Valid until {day(notAfter)}</p>
            {me.isSuccess && (
                <>
                    <p className={styles.rights}>{rightsLine(me.data)}</p>
                    <p className={styles.asOf}>
                        As of {moment(me.data.checkedAt)}
                        <IconButton
                            label="Read your rights again"
                            size="xsmall"
                            variant="ghost"
                            disabled={refreshing}
                            onClick={() => void refresh()}
                        >
                            <RefreshCw aria-hidden="true" />
                        </IconButton>
                    </p>
                </>
            )}
        </>
    );
}
