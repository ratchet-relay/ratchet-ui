import { KeyRound, ShieldAlert, Unplug } from "lucide-react";
import { Outlet, useOutletContext, useParams } from "react-router";
import { day } from "../account/dates";
import { ApiProblem } from "../api/problem";
import { ButtonLink } from "../components/Button/Button";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { PageLoader } from "../components/Loader/Loader";
import { useClusters, type ClusterItem } from "../clusters/queries";
import { accessOf } from "../clusters/status";
import { NotFound } from "../routes/NotFound";
import { useMe, type Me } from "./queries";

/** What every page of a cluster gets from its frame: the cluster, and the user's rights there. */
export interface ClusterView {
    cluster: ClusterItem;
    me: Me;
}

/** The cluster and the rights of the page being shown, from {@link ClusterFrame}. */
export function useClusterView(): ClusterView {
    return useOutletContext<ClusterView>();
}

/**
 * The frame of every `/c/:clusterId` page (`f1.md` section 17). It first looks the cluster up in
 * the directory, which calls no cluster: without a usable certificate it says so (connect, replace,
 * or wait for setup) and calls nothing. Otherwise it reads the user's rights, then shows the page.
 */
export function ClusterFrame() {
    const id = Number(useParams().clusterId);

    if (!Number.isSafeInteger(id) || id <= 0) {
        return <NotFound />;
    }

    return <Frame key={id} id={id} />;
}

function Frame({ id }: { id: number }) {
    const clusters = useClusters();

    if (clusters.isPending) {
        return <PageLoader />;
    }

    if (clusters.isError) {
        return (
            <ErrorState
                size="page"
                error={clusters.error}
                onRetry={() => void clusters.refetch()}
                retrying={clusters.isFetching}
            />
        );
    }

    const cluster = clusters.data.find((c) => c.id === id);

    if (cluster === undefined) {
        return <NotFound />;
    }

    const access = accessOf(cluster);

    switch (access.kind) {
        case "pending":
            return <Pending cluster={cluster} />;
        case "notConnected":
            return <NotConnected cluster={cluster} />;
        case "expired":
            return <Expired cluster={cluster} notAfter={access.notAfter} />;
        case "connected":
            return <Connected cluster={cluster} />;
    }
}

/** A usable certificate: the rights first, then the page. */
function Connected({ cluster }: { cluster: ClusterItem }) {
    const me = useMe(cluster.id);

    if (me.isPending) {
        return <PageLoader />;
    }

    if (me.isError) {
        const problem = me.error instanceof ApiProblem ? me.error : null;

        if (problem?.is("certificateExpired") === true) {
            return <Expired cluster={cluster} notAfter={problem.body.notAfter ?? null} />;
        }

        if (problem?.is("noCertificate") === true) {
            return <NotConnected cluster={cluster} />;
        }

        return (
            <ErrorState
                size="page"
                error={me.error}
                onRetry={() => void me.refetch()}
                retrying={me.isFetching}
            />
        );
    }

    return <Outlet context={{ cluster, me: me.data } satisfies ClusterView} />;
}

function certificatePage(cluster: ClusterItem): string {
    return `/clusters/${String(cluster.id)}/certificate`;
}

function NotConnected({ cluster }: { cluster: ClusterItem }) {
    return (
        <EmptyState
            size="page"
            icon={Unplug}
            title={`You're not connected to ${cluster.name}`}
            text="Ratchet UI reads a cluster with your own certificate for it. Add yours to see this cluster."
            action={
                <ButtonLink to={certificatePage(cluster)} variant="primary">
                    Connect
                </ButtonLink>
            }
        />
    );
}

function Expired({ cluster, notAfter }: { cluster: ClusterItem; notAfter: string | null }) {
    return (
        <EmptyState
            size="page"
            icon={ShieldAlert}
            title={
                notAfter === null
                    ? `Your certificate for ${cluster.name} has expired`
                    : `Your certificate for ${cluster.name} expired ${day(notAfter)}`
            }
            text="Replace it to read this cluster again."
            action={
                <ButtonLink to={certificatePage(cluster)} variant="primary">
                    Replace
                </ButtonLink>
            }
        />
    );
}

function Pending({ cluster }: { cluster: ClusterItem }) {
    return (
        <EmptyState
            size="page"
            icon={KeyRound}
            title={`${cluster.name} is still being set up`}
            text="It can be read once whoever added it finishes connecting it."
            action={
                <ButtonLink to={`/clusters/${String(cluster.id)}`} variant="secondary">
                    Open its page
                </ButtonLink>
            }
        />
    );
}
