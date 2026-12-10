import type { ReactNode } from "react";
import { Notice } from "../components/Notice/Notice";
import { Spinner } from "../components/Spinner/Spinner";
import { useSignInMethods } from "./queries";
import styles from "./auth.module.css";
import { say } from "./words";

export type Methods = NonNullable<ReturnType<typeof useSignInMethods>["data"]>;

interface WithMethodsProps {
    /** The page, once the methods are read. */
    children: (methods: Methods) => ReactNode;
}

/** Reads the sign-in methods, then shows the page that depends on them. */
export function WithMethods({ children }: WithMethodsProps) {
    const methods = useSignInMethods();

    if (methods.isPending) {
        return (
            <p className={styles.inline}>
                <Spinner />
                Reading the sign-in methods
            </p>
        );
    }

    if (methods.isError) {
        return (
            <Notice tone="danger" title="The sign-in methods cannot be read" live>
                <p>{say(methods.error, {})}</p>
            </Notice>
        );
    }

    return <>{children(methods.data)}</>;
}
