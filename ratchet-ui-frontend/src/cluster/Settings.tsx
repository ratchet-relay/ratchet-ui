import { Card } from "../components/Card/Card";
import { KeyValue } from "../components/KeyValue/KeyValue";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count, size } from "./format";
import { PageHead } from "./PageHead";
import { useSettings, type ClusterSettings } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayRead, WITHHELD } from "./rights";

/** The cluster-wide settings, read only (the canvas's Cluster settings; changes come with F6). */
export function Settings() {
    const { cluster, me } = useClusterView();
    const allowed = mayRead(me, "settings");
    const settings = useSettings(cluster.id, allowed);
    return (
        <div className={styles.page}>
            <PageHead
                title="Cluster settings"
                actions={<Refresh queries={allowed ? [settings] : []} />}
            />
            <Reading
                query={settings}
                allowed={allowed}
                loading="Loading settings"
                withheld={
                    <Card title="Settings">
                        <p className={styles.muted}>{WITHHELD.settings}</p>
                    </Card>
                }
            >
                {(s) => <Values settings={s} />}
            </Reading>
        </div>
    );
}

function Values({ settings }: { settings: ClusterSettings }) {
    return (
        <Card title="Settings" description="Each applies to the whole cluster.">
            <KeyValue
                rows={[
                    [
                        "Max frame size",
                        `${size(settings.maxFrameBytes)}: the largest message any topic may allow`,
                    ],
                    [
                        "Max in-flight appends",
                        `${count(settings.maxInflightAppends)} per partition leader`,
                    ],
                    [
                        "Min voters",
                        `${count(settings.minVoters)}: writes stop below this many voting members`,
                    ],
                    ["Max groups", count(settings.maxGroups)],
                ]}
            />
        </Card>
    );
}
