import { Outlet } from "react-router";
import { Banner } from "../components/Banner/Banner";
import { ButtonLink } from "../components/Button/Button";
import { useBoot } from "../session/useBoot";
import { AdminLostBanner, adminLost } from "./AdminLostBanner";
import { useBanners } from "./banners";
import styles from "./Shell.module.css";
import { Sidebar } from "./Sidebar";
import { TopBar } from "./TopBar";

/**
 * The signed-in app's frame: the sidebar; then the banners, the top bar and the page. Of the
 * backend's banners only a lost UI admin shows yet; the others come with the admin screens (F7)
 * and recovery (F8).
 */
export function Shell() {
    const boot = useBoot();
    const banners = useBanners();

    if (boot.kind !== "signedIn") {
        return null;
    }

    const { session, firstCluster } = boot;
    return (
        <div className={styles.shell}>
            <Sidebar session={session} firstCluster={firstCluster} />
            <div className={styles.main}>
                <div className={styles.banners}>
                    {banners.data?.banners.map((b) => {
                        const lost = adminLost(b);
                        return (
                            lost && (
                                <AdminLostBanner
                                    key={`${lost.cause}-${String(lost.clusterId)}`}
                                    lost={lost}
                                />
                            )
                        );
                    })}
                    {boot.recoveryAccount && (
                        <Banner tone="warning">
                            <strong>Recovery in progress.</strong> You are signed in as the recovery
                            account; only the recovery screens are open.
                        </Banner>
                    )}
                    {firstCluster && session.canAddCluster && (
                        <Banner
                            tone="warning"
                            action={
                                <ButtonLink to="/clusters/add" small>
                                    Connect to a new cluster
                                </ButtonLink>
                            }
                        >
                            <strong>Setup is not finished:</strong> connect to the first cluster.
                            Until then, no one else can use Ratchet UI.
                        </Banner>
                    )}
                </div>
                <TopBar session={session} firstCluster={firstCluster} />
                <main className={styles.page}>
                    <Outlet />
                </main>
            </div>
        </div>
    );
}
