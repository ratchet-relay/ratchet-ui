import styles from "./clusters.module.css";

/** An issued cluster's intermediate CA: the CSR, the signed chain, rekey. Built in F4b. */
export function Issuer() {
    return <p className={styles.muted}>The intermediate CA's page comes with F4b.</p>;
}
