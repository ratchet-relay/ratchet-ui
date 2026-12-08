import { KeyRound } from "lucide-react";
import githubOnDark from "../../assets/providers/github-on-dark.svg";
import githubOnLight from "../../assets/providers/github-on-light.svg";
import google from "../../assets/providers/google.svg";
import type { ProviderLogo as Logo } from "../../api/values";
import { useShownTheme } from "../../theme/useShownTheme";
import styles from "./ProviderLogo.module.css";

/** A login method's logo, beside its name: GitHub's and Google's own marks, a key for any OIDC. */
export function ProviderLogo({ logo }: { logo: Logo }) {
    const theme = useShownTheme();

    if (logo === "oidc") {
        return <KeyRound className={styles.logo} aria-hidden="true" />;
    }

    const github = theme === "dark" ? githubOnDark : githubOnLight;
    return <img className={styles.logo} src={logo === "github" ? github : google} alt="" />;
}
