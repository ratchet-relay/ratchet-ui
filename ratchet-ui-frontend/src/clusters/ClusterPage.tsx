import { Link, useNavigate, useParams } from "react-router";
import { ApiProblem } from "../api/problem";
import { Badge } from "../components/Badge/Badge";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { Notice } from "../components/Notice/Notice";
import { PageLoader } from "../components/Loader/Loader";
import { Tabs, type Tab } from "../components/Tabs/Tabs";
import { NotFound } from "../routes/NotFound";
import { useBoot } from "../session/useBoot";
import { About } from "./About";
import styles from "./clusters.module.css";
import { Issuer } from "./Issuer";
import { useCertificate, useCluster } from "./queries";
import { isIssued, modeName } from "./status";
import { YourCertificate } from "./YourCertificate";

type ClusterTab = "about" | "certificate" | "issuer";

/** The tab of an address: `/clusters/:id` is About; `.../certificate`, `.../issuer`. */
function tabOf(segment: string | undefined): ClusterTab | null {
    if (segment === undefined) {
        return "about";
    }

    return segment === "certificate" || segment === "issuer" ? segment : null;
}

/**
 * One cluster (`f1.md` section 16, point 5): About, what the UI stores, open to everyone; Your
 * certificate, to connect, replace or remove it; and on an issued cluster its Intermediate CA.
 * Each tab has its address, as the account page's.
 */
export function ClusterPage() {
    const params = useParams();
    const id = Number(params.id);
    const tab = tabOf(params.tab);

    if (!Number.isSafeInteger(id) || id <= 0 || tab === null) {
        return <NotFound />;
    }

    return <Cluster key={id} id={id} tab={tab} />;
}

function Cluster({ id, tab }: { id: number; tab: ClusterTab }) {
    const boot = useBoot();
    const navigate = useNavigate();
    const cluster = useCluster(id);
    const certificate = useCertificate(id);

    if (boot.kind !== "signedIn") {
        return null;
    }

    if (cluster.isError) {
        return cluster.error instanceof ApiProblem && cluster.error.is("notFound") ? (
            <NotFound />
        ) : (
            <ErrorState
                size="page"
                error={cluster.error}
                onRetry={() => void cluster.refetch()}
                retrying={cluster.isFetching}
            />
        );
    }

    if (certificate.isError) {
        return (
            <ErrorState
                size="page"
                error={certificate.error}
                onRetry={() => void certificate.refetch()}
                retrying={certificate.isFetching}
            />
        );
    }

    if (cluster.isPending || certificate.isPending) {
        return <PageLoader />;
    }

    const c = cluster.data;
    const mine = certificate.data;
    const pending = c.state === "pending";
    const creator = pending && c.createdBy === boot.session.id;
    // What to show, from the stored certificate; the backend checks again at each change (point 6).
    const manages = creator || (mine?.adminAll ?? false);
    const showIssuer = isIssued(c.mode) && (mine !== null || creator);

    if (tab === "issuer" && !showIssuer) {
        return <NotFound />;
    }

    const base = `/clusters/${String(id)}`;
    const tabs: Tab[] = [
        { value: "about", label: "About", content: <About cluster={c} manages={manages} /> },
        {
            value: "certificate",
            label: "Your certificate",
            content: <YourCertificate cluster={c} certificate={mine} />,
        },
    ];

    if (showIssuer) {
        tabs.push({
            value: "issuer",
            label: "Intermediate CA",
            content: <Issuer cluster={c} manages={manages} />,
        });
    }

    return (
        <div className={styles.page}>
            <div className={styles.head}>
                <p className={styles.crumbs}>
                    <Link to="/clusters">Clusters</Link> / {c.name}
                </p>
                <div className={styles.titleRow}>
                    <h1 className={styles.title}>{c.name}</h1>
                    <Badge tone={isIssued(c.mode) ? "info" : "neutral"}>{modeName(c.mode)}</Badge>
                    {pending && <Badge tone="warning">Pending</Badge>}
                </div>
            </div>
            {creator && (
                <Notice tone="warning" title={`${c.name} is pending`}>
                    {c.issuer?.ready
                        ? "It stays pending until you enroll on Your certificate"
                        : "It stays pending until you upload the intermediate CA's signed chain, then enroll on Your certificate"}{" "}
                    with a certificate that is admin on * there. Only you, who added it, can finish
                    it.
                </Notice>
            )}
            <Tabs
                label={c.name}
                value={tab}
                onValueChange={(value) => {
                    void navigate(value === "about" ? base : `${base}/${value}`);
                }}
                tabs={tabs}
            />
        </div>
    );
}
