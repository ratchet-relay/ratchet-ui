import type { ProviderLogo as Logo } from "../../api/values";
import { ProviderLogo } from "../ProviderLogo/ProviderLogo";
import styles from "./ProviderButton.module.css";

interface ProviderButtonProps {
    /** Where signing in starts (the backend's sign-in URL): the browser leaves the app. */
    href: string;
    name: string;
    logo: Logo | null;
    /** Runs before the browser leaves. */
    onClick?: () => void;
}

/** "Sign in with ...": the provider's logo at the left, the label centered. */
export function ProviderButton({ href, name, logo, onClick }: ProviderButtonProps) {
    return (
        <a className={styles.button} href={href} onClick={onClick}>
            {logo !== null && (
                <span className={styles.logo}>
                    <ProviderLogo logo={logo} />
                </span>
            )}
            Sign in with {name}
        </a>
    );
}
