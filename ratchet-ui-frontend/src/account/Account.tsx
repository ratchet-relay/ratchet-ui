import { useNavigate, useParams } from "react-router";
import { Tabs } from "../components/Tabs/Tabs";
import { NotFound } from "../routes/NotFound";
import { useBoot } from "../session/useBoot";
import { Activity } from "./Activity";
import styles from "./account.module.css";
import { Profile } from "./Profile";
import { SignInAndUnlock } from "./SignInAndUnlock";

/** The tab of an address: `/account` is Profile; `/account/sign-in`, `/account/activity`. */
function tabOf(segment: string | undefined): string | null {
    if (segment === undefined) {
        return "profile";
    }

    return segment === "sign-in" || segment === "activity" ? segment : null;
}

/**
 * The signed-in user's account: profile, email and password; sign-in methods, passkeys and the
 * passphrase; their own activity. Each tab has its address, so a link and Back reach it.
 */
export function Account() {
    const boot = useBoot();
    const navigate = useNavigate();
    const tab = tabOf(useParams().tab);

    if (boot.kind !== "signedIn") {
        return null;
    }

    if (tab === null) {
        return <NotFound />;
    }

    const session = boot.session;
    return (
        <div className={styles.page}>
            <h1 className={styles.title}>Account</h1>
            <Tabs
                label="Account"
                value={tab}
                onValueChange={(value) => {
                    void navigate(value === "profile" ? "/account" : `/account/${value}`);
                }}
                tabs={[
                    { value: "profile", label: "Profile", content: <Profile session={session} /> },
                    {
                        value: "sign-in",
                        label: "Sign-in and unlock",
                        content: <SignInAndUnlock session={session} />,
                    },
                    { value: "activity", label: "Your activity", content: <Activity /> },
                ]}
            />
        </div>
    );
}
