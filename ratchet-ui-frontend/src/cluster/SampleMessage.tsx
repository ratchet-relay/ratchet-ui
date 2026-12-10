import type { UseQueryResult } from "@tanstack/react-query";
import { Download, RefreshCw } from "lucide-react";
import { moment } from "../account/dates";
import { Button } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { CodeBlock } from "../components/CodeBlock/CodeBlock";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { Tabs, type Tab } from "../components/Tabs/Tabs";
import styles from "./cluster.module.css";
import { count, fromBase64, hexDump, size } from "./format";
import { MAX_SAMPLE_BYTES, type Topic, type TopicSample } from "./queries";
import { Reading } from "./Reading";

/** How much of the value the Hex view shows. */
const HEX_BYTES = 64;

const TITLE = "Sample message";

const WHICH = "One message the topic holds, as the server picks it: not always the newest.";

const WITHHELD = "Your certificate cannot consume this topic, so its messages stay hidden.";

interface SampleMessageProps {
    topic: Topic;
    /** The sample read; disabled when {@link allowed} is false. */
    sample: UseQueryResult<TopicSample | null>;
    /** Whether the certificate may consume the topic. */
    allowed: boolean;
    /** How many bytes the read asked for. */
    budget: number;
    /** Reads again, asking for this many bytes. */
    onLoadMore: (budget: number) => void;
}

/**
 * One message of the topic, where the certificate may consume it: the one the server's sample read
 * gives, not always the newest. When and where it was committed, and its value as text when it is
 * plain UTF-8, else as hex, with Download for the whole value. Read when the page opens and on Load
 * again.
 */
export function SampleMessage({ topic, sample, allowed, budget, onLoadMore }: SampleMessageProps) {
    const withheld = (
        <Card title={TITLE}>
            <p className={styles.muted}>{WITHHELD}</p>
        </Card>
    );
    return (
        <Reading
            query={sample}
            allowed={allowed}
            loading="Loading a sample message"
            withheld={withheld}
        >
            {(s) => (
                <Card
                    title={TITLE}
                    description={s === null ? undefined : WHICH}
                    actions={<Actions topic={topic} sample={sample} message={s} />}
                >
                    {s === null ? (
                        <p className={styles.muted}>No messages yet.</p>
                    ) : (
                        <Message message={s} budget={budget} onLoadMore={onLoadMore} />
                    )}
                </Card>
            )}
        </Reading>
    );
}

interface ActionsProps {
    topic: Topic;
    sample: UseQueryResult<TopicSample | null>;
    message: TopicSample | null;
}

/** Load again, and Download when the value came. */
function Actions({ topic, sample, message }: ActionsProps) {
    const value = message?.value;
    return (
        <>
            <Button small busy={sample.isFetching} onClick={() => void sample.refetch()}>
                <RefreshCw aria-hidden="true" />
                Load again
            </Button>
            {message !== null && value !== null && value !== undefined && (
                <Button
                    small
                    onClick={() => {
                        download(topic.name, message, fromBase64(value));
                    }}
                >
                    <Download aria-hidden="true" />
                    Download
                </Button>
            )}
        </>
    );
}

interface MessageProps {
    message: TopicSample;
    budget: number;
    onLoadMore: (budget: number) => void;
}

function Message({ message, budget, onLoadMore }: MessageProps) {
    return (
        <div className={styles.stack}>
            <KeyValue
                rows={[
                    ["Message ID", <span className={styles.mono}>{message.messageId}</span>],
                    ["Sequence", count(message.sequence)],
                    ["Committed", moment(message.commitTime)],
                    [
                        "Schema version",
                        message.schemaVersion === 0 ? "None" : String(message.schemaVersion),
                    ],
                    ["Size", size(message.valueSize)],
                ]}
            />
            <Value message={message} budget={budget} onLoadMore={onLoadMore} />
        </div>
    );
}

/**
 * The value: Text when the server found it plain UTF-8, and Hex of its first bytes. A value larger
 * than the read asked for did not come: it says so, and offers to ask for up to 1 MB.
 */
function Value({ message, budget, onLoadMore }: MessageProps) {
    const value = message.value;

    if (value === null || value === undefined) {
        const more = budget < MAX_SAMPLE_BYTES && message.valueSize < MAX_SAMPLE_BYTES;
        return (
            <div className={styles.health}>
                <p className={styles.muted}>
                    {more
                        ? `The value is larger than the ${size(budget)} this view loads first.`
                        : `The value is too large to show here (the most is ${size(MAX_SAMPLE_BYTES)}).`}
                </p>
                {more && (
                    <Button
                        small
                        onClick={() => {
                            onLoadMore(MAX_SAMPLE_BYTES);
                        }}
                    >
                        Load up to {size(MAX_SAMPLE_BYTES)}
                    </Button>
                )}
            </div>
        );
    }

    const bytes = fromBase64(value);
    const tabs: Tab[] = [];
    const text = message.text;

    if (text !== null && text !== undefined) {
        tabs.push({ value: "text", label: "Text", content: <CodeBlock>{text}</CodeBlock> });
    }

    tabs.push({ value: "hex", label: "Hex", content: <Hex bytes={bytes} /> });
    return <Tabs label="Value" tabs={tabs} />;
}

function Hex({ bytes }: { bytes: Uint8Array }) {
    const shown = bytes.subarray(0, HEX_BYTES);
    const line =
        shown.length < bytes.length
            ? `First ${String(shown.length)} of ${count(bytes.length)} bytes. Download has the whole value.`
            : `All ${size(bytes.length)}.`;
    return (
        <div className={styles.stack}>
            <CodeBlock small>{hexDump(shown)}</CodeBlock>
            <p className={styles.muted}>{line}</p>
        </div>
    );
}

/** Saves the value as a file: text as `.txt`, anything else as `.bin`. */
function download(topic: string, message: TopicSample, bytes: Uint8Array<ArrayBuffer>) {
    const text = message.text !== null && message.text !== undefined;
    const type = text ? "text/plain" : "application/octet-stream";
    const url = URL.createObjectURL(new Blob([bytes], { type }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `${topic}-${String(message.sequence)}.${text ? "txt" : "bin"}`;
    link.click();
    URL.revokeObjectURL(url);
}
