import styles from "./CodeBlock.module.css";

interface CodeBlockProps {
    /** The text, shown as is. */
    children: string;
    /** Smaller text, for a long line shown as an example. */
    small?: boolean;
}

/** Text from a machine (a log line, a command, a PEM block), in a box, wrapping. */
export function CodeBlock({ children, small = false }: CodeBlockProps) {
    return <pre className={`${styles.code} ${small ? styles.small : ""}`.trim()}>{children}</pre>;
}
