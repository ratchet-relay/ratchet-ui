import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { api, done } from "../api/client";
import type { AdminLostCause } from "../api/values";
import { moment } from "../account/dates";
import { useRefreshMe } from "../cluster/queries";
import { Banner } from "../components/Banner/Banner";
import { Button } from "../components/Button/Button";
import { describeFailure } from "../components/ErrorState/failure";
import { useToast } from "../components/Toast/Toast";
import { BANNERS_KEY, type BannerItem } from "./banners";

/** What an `adminLost` banner always carries. */
interface AdminLost {
    cause: AdminLostCause;
    clusterId: number;
    cluster: string;
    principal: string;
    checkedAt: string;
    rightsKnown: boolean;
    bootstrapOnly: boolean;
    proofHours: number;
}

/** The `adminLost` fields of a banner, or null when one is missing. */
export function adminLost(banner: BannerItem): AdminLost | null {
    const { cause, clusterId, cluster, principal, checkedAt, proofHours } = banner;

    if (
        banner.kind !== "adminLost" ||
        (cause !== "dropped" && cause !== "stale") ||
        clusterId == null ||
        cluster == null ||
        principal == null ||
        checkedAt == null ||
        proofHours == null
    ) {
        return null;
    }

    return {
        cause,
        clusterId,
        cluster,
        principal,
        checkedAt,
        rightsKnown: banner.rightsKnown ?? true,
        bootstrapOnly: banner.bootstrapOnly ?? false,
        proofHours,
    };
}

/**
 * Tells a user who is no longer a UI admin why, and how to get it back: the rights read that found
 * the rule gone (dismissible), or a proof too old (reading the rights again renews it).
 */
export function AdminLostBanner({ lost }: { lost: AdminLost }) {
    const queryClient = useQueryClient();
    const toast = useToast();
    const { refresh, refreshing } = useRefreshMe(lost.clusterId);
    const [dismissing, setDismissing] = useState(false);
    const readAgain = async () => {
        try {
            await refresh();
        } catch (error) {
            toast.error("Could not read your rights", describeFailure(error).detail);
        }
    };
    const dismiss = async () => {
        setDismissing(true);

        try {
            await done(api.POST("/api/banners/admin-lost/dismiss"));
            await queryClient.invalidateQueries({ queryKey: BANNERS_KEY });
        } catch (error) {
            toast.error("Could not dismiss the notice", describeFailure(error).detail);
        } finally {
            setDismissing(false);
        }
    };
    return (
        <Banner
            tone="warning"
            action={
                <>
                    <Button small disabled={refreshing} onClick={() => void readAgain()}>
                        Read your rights again
                    </Button>
                    {lost.cause === "dropped" && (
                        <Button
                            small
                            variant="ghost"
                            disabled={dismissing}
                            onClick={() => void dismiss()}
                        >
                            Dismiss
                        </Button>
                    )}
                </>
            }
        >
            {lost.cause === "dropped" ? <Dropped lost={lost} /> : <Stale lost={lost} />}
        </Banner>
    );
}

function Dropped({ lost }: { lost: AdminLost }) {
    const when = moment(lost.checkedAt);
    const grant = `rr_acl create-principal --grant='*:all' ${lost.principal}`;
    const fix = (
        <>
            To get it back, grant it on the cluster, for example <code>{grant}</code>, then read
            your rights again.
        </>
    );

    if (!lost.rightsKnown) {
        return (
            <>
                <strong>You&apos;re no longer a UI admin.</strong> A rights read on {lost.cluster} (
                {when}) was refused the list of ACL records, so admin on * could not be proven for{" "}
                {lost.principal}. Read your rights again once the cluster lists them.
            </>
        );
    }

    if (lost.bootstrapOnly) {
        return (
            <>
                <strong>You&apos;re no longer a UI admin.</strong> A rights read on {lost.cluster} (
                {when}) found {lost.principal} admin there only as the server&apos;s
                admin_principal, which Ratchet UI does not count. {fix}
            </>
        );
    }

    return (
        <>
            <strong>You&apos;re no longer a UI admin.</strong> A rights read on {lost.cluster} (
            {when}) found no ACL record with admin on * for {lost.principal}. {fix}
        </>
    );
}

function Stale({ lost }: { lost: AdminLost }) {
    return (
        <>
            <strong>Your UI admin rights lapsed.</strong> Your last proof of admin on * was read on{" "}
            {lost.cluster} ({moment(lost.checkedAt)}), more than {lost.proofHours} hours ago. Read
            your rights again to renew it.
        </>
    );
}
