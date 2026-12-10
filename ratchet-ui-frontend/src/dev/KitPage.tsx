import { Ellipsis, Plus, Server, Trash2 } from "lucide-react";
import { useState } from "react";
import { ApiProblem } from "../api/problem";
import { Badge } from "../components/Badge/Badge";
import { Banner } from "../components/Banner/Banner";
import { Button, IconButton } from "../components/Button/Button";
import { Checkbox } from "../components/Checkbox/Checkbox";
import { ChipsInput } from "../components/ChipsInput/ChipsInput";
import { ChoiceCards } from "../components/ChoiceCards/ChoiceCards";
import { CodeBlock } from "../components/CodeBlock/CodeBlock";
import { Copyable } from "../components/Copyable/Copyable";
import { Dialog } from "../components/Dialog/Dialog";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { ExternalLink } from "../components/ExternalLink/ExternalLink";
import { FileDrop } from "../components/FileDrop/FileDrop";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { PageLoader, SectionLoader } from "../components/Loader/Loader";
import { Notice } from "../components/Notice/Notice";
import { ProductMark } from "../components/ProductMark/ProductMark";
import { ProviderButton } from "../components/ProviderButton/ProviderButton";
import { RadioGroup } from "../components/RadioGroup/RadioGroup";
import { SelectField } from "../components/SelectField/SelectField";
import { Spinner } from "../components/Spinner/Spinner";
import { Switch } from "../components/Switch/Switch";
import { TextArea } from "../components/TextArea/TextArea";
import { TextField } from "../components/TextField/TextField";
import { UnitField } from "../components/UnitField/UnitField";
import { useToast } from "../components/Toast/Toast";
import { Tooltip } from "../components/Tooltip/Tooltip";
import { chooseTheme, useThemeChoice, type ThemeChoice } from "../theme/themeChoice";
import styles from "./KitPage.module.css";
import { StructureSpecimens } from "./KitStructure";
import { Specimen } from "./Specimen";

/** How long the page loader shows when asked for. */
const PAGE_LOADER_MS = 3000;

/**
 * The kit sandbox (`/#/dev/kit`, only in `npm run dev`): every kit part in its states, light and
 * dark side by side, to check against the canvas. No backend needed. Popups (tooltips, dialogs,
 * toasts, the page loader) and images (the product mark, provider logos) follow the page's theme,
 * chosen at the top.
 */
export function KitPage() {
    return (
        <div className={styles.page}>
            <PageHead />
            <div className={styles.columns}>
                <section className={`${styles.column} ${styles.light}`} aria-label="Light">
                    <Specimens />
                </section>
                <section className={`${styles.column} ${styles.dark}`} aria-label="Dark">
                    <Specimens />
                </section>
            </div>
        </div>
    );
}

function PageHead() {
    const choice = useThemeChoice();
    const [loading, setLoading] = useState(false);
    const showLoader = () => {
        setLoading(true);
        setTimeout(() => {
            setLoading(false);
        }, PAGE_LOADER_MS);
    };
    return (
        <header className={styles.head}>
            <h1 className={styles.title}>Kit sandbox</h1>
            <SelectField
                label="Page theme (popups, marks, logos)"
                value={choice}
                options={[
                    ["system", "System"],
                    ["light", "Light"],
                    ["dark", "Dark"],
                ]}
                onChange={(event) => {
                    chooseTheme(event.target.value as ThemeChoice);
                }}
            />
            <Button onClick={showLoader}>Show the page loader for 3 s</Button>
            {loading && <PageLoader />}
        </header>
    );
}

function Specimens() {
    return (
        <>
            <Specimen title="Product mark">
                <ProductMark place="shell" />
            </Specimen>
            <ButtonSpecimens />
            <FieldSpecimens />
            <ChoiceSpecimens />
            <FileDropSpecimens />
            <Specimen title="Badges">
                <div className={styles.row}>
                    <Badge>Built in</Badge>
                    <Badge tone="success">Active</Badge>
                    <Badge tone="warning">Pending</Badge>
                    <Badge tone="danger">Disabled</Badge>
                    <Badge tone="info">Issued</Badge>
                </div>
            </Specimen>
            <NoticeSpecimens />
            <CopySpecimens />
            <Specimen title="Key and value">
                <KeyValue
                    rows={[
                        ["SPIFFE ID", <Copyable key="id" value="spiffe://corp/a" what="ID" />],
                        ["Valid", "Mar 14, 2026 to Mar 14, 2027"],
                        [
                            "Docs",
                            <ExternalLink key="l" href="https://example.com">
                                Guide
                            </ExternalLink>,
                        ],
                    ]}
                />
            </Specimen>
            <StateSpecimens />
            <PopupSpecimens />
            <StructureSpecimens />
        </>
    );
}

function ButtonSpecimens() {
    return (
        <Specimen title="Buttons">
            <div className={styles.row}>
                <Button variant="primary">Primary</Button>
                <Button>Secondary</Button>
                <Button variant="ghost">Ghost</Button>
                <Button variant="danger">Danger, in a confirm</Button>
                <Button variant="dangerOutline">Danger, on a page</Button>
            </div>
            <div className={styles.row}>
                <Button variant="primary" small>
                    Small
                </Button>
                <Button small>
                    <Plus aria-hidden="true" />
                    With icon
                </Button>
                <Button variant="primary" disabled>
                    Disabled
                </Button>
                <Button variant="primary" busy>
                    Saving…
                </Button>
                <Button variant="danger" busy>
                    Removing…
                </Button>
                <Button busy>Checking…</Button>
            </div>
            <div className={styles.row}>
                <IconButton label="More">
                    <Ellipsis aria-hidden="true" />
                </IconButton>
                <IconButton label="More (small)" size="small">
                    <Ellipsis aria-hidden="true" />
                </IconButton>
                <IconButton label="Actions for prod-eu" size="xsmall">
                    <Ellipsis aria-hidden="true" />
                </IconButton>
                <IconButton label="Remove (outline)" variant="dangerOutline" size="small">
                    <Trash2 aria-hidden="true" />
                </IconButton>
                <IconButton label="Disabled" disabled>
                    <Ellipsis aria-hidden="true" />
                </IconButton>
            </div>
            <div className={styles.narrow}>
                <Button variant="primary" block>
                    Sign in (block)
                </Button>
            </div>
        </Specimen>
    );
}

function FieldSpecimens() {
    const [domains, setDomains] = useState<string[]>(["corp.example"]);
    const [size, setSize] = useState({ amount: "4", unit: "MB" });
    return (
        <Specimen title="Fields">
            <div className={styles.grid}>
                <TextField
                    label="Cluster name"
                    placeholder="prod-eu"
                    help="Shown in the switcher."
                />
                <TextField label="Port" defaultValue="70000" error="Between 1 and 65535" />
                <TextField label="Password" type="password" defaultValue="secret" />
                <TextField label="Disabled" defaultValue="fixed" disabled />
                <SelectField
                    label="Mode"
                    options={[
                        ["b", "Uploaded certificates"],
                        ["d", "Issued certificates"],
                    ]}
                />
                <ChipsInput
                    label="Allowed domains"
                    values={domains}
                    onChange={setDomains}
                    placeholder="Add a domain"
                />
                <UnitField
                    label="Max message size"
                    unitLabel="Max message size unit"
                    help="Up to the cluster's max frame size, 4 MB."
                    amount={size.amount}
                    unit={size.unit}
                    units={[
                        ["KB", "KB"],
                        ["MB", "MB"],
                    ]}
                    onAmountChange={(amount) => {
                        setSize({ ...size, amount });
                    }}
                    onUnitChange={(unit) => {
                        setSize({ ...size, unit });
                    }}
                />
            </div>
            <TextArea label="Server CA" placeholder="-----BEGIN CERTIFICATE-----" rows={3} />
            <TextArea label="Note" prose rows={2} defaultValue="Plain words, in the sans font." />
        </Specimen>
    );
}

function ChoiceSpecimens() {
    const [checked, setChecked] = useState(true);
    const [on, setOn] = useState(false);
    const [radio, setRadio] = useState<string | null>("open");
    const [card, setCard] = useState<string | null>("b");
    return (
        <Specimen title="Choices">
            <Checkbox checked={checked} onCheckedChange={setChecked}>
                Offer clearing the other admins
            </Checkbox>
            <Checkbox checked={false} onCheckedChange={() => undefined} disabled>
                Disabled
            </Checkbox>
            <Switch
                checked={on}
                onCheckedChange={setOn}
                label="Local accounts"
                description="People register with an e-mail address and a password."
            />
            <RadioGroup
                label="Registration"
                value={radio}
                onValueChange={setRadio}
                options={[
                    { value: "open", label: "Open", detail: "Anyone who can sign in." },
                    { value: "approval", label: "With approval", detail: "An admin approves." },
                ]}
            />
            <ChoiceCards
                label="Certificates"
                value={card}
                onValueChange={setCard}
                choices={[
                    { value: "b", title: "Uploaded", detail: "Each user's own.", icon: <Server /> },
                    { value: "d", title: "Issued", detail: "Ratchet UI signs.", icon: <Plus /> },
                ]}
            />
        </Specimen>
    );
}

function FileDropSpecimens() {
    const [file, setFile] = useState<File | null>(null);
    const [chosen, setChosen] = useState<File | null>(
        new File(["-----BEGIN CERTIFICATE-----"], "client.pem"),
    );
    return (
        <Specimen title="File drop">
            <FileDrop label="Certificate" maxBytes={65536} file={file} onFileChange={setFile} />
            <FileDrop label="Chosen" maxBytes={65536} file={chosen} onFileChange={setChosen} />
            <FileDrop
                label="Wrong file"
                maxBytes={65536}
                file={null}
                onFileChange={() => undefined}
                error="Not a PEM certificate"
            />
        </Specimen>
    );
}

function NoticeSpecimens() {
    return (
        <Specimen title="Notices and banners">
            <Notice tone="info" title="Info">
                Sessions end after 30 minutes idle.
            </Notice>
            <Notice tone="success">Settings saved.</Notice>
            <Notice tone="warning" title="Warning">
                The certificate expires in 5 days.
            </Notice>
            <Notice tone="danger" title="Danger">
                The cluster cannot be reached.
            </Notice>
            <Banner tone="info">Ratchet UI was updated.</Banner>
            <Banner tone="warning" action={<Button small>Review</Button>}>
                A recovery ran.
            </Banner>
            <Banner tone="danger">The master key is wrong.</Banner>
        </Specimen>
    );
}

function CopySpecimens() {
    return (
        <Specimen title="Copy">
            <Copyable value="3F:A2:9C:7B:11" what="fingerprint" />
            <CodeBlock copy={{ text: "rr_acl create-principal", what: "command" }}>
                rr_acl create-principal --grant=&apos;*:all&apos;
            </CodeBlock>
            <CodeBlock small>https://ui.example/login/oauth2/code/github</CodeBlock>
        </Specimen>
    );
}

function StateSpecimens() {
    const problem = new ApiProblem({
        status: 500,
        title: "Something failed on the server",
        detail: "The request could not be completed. Try again; if it keeps failing, tell an admin.",
        reason: "serverError",
    });
    return (
        <Specimen title="Loading, empty, error">
            <div className={styles.row}>
                <Spinner />
                <span>Inline wait</span>
            </div>
            <SectionLoader />
            <EmptyState
                title="No topics you can see"
                text="Your certificate gives no rights on any topic of prod-eu yet."
                action={
                    <Button variant="primary" small>
                        <Plus aria-hidden="true" />
                        Create topic
                    </Button>
                }
            />
            <EmptyState
                size="page"
                icon={Server}
                title="No clusters yet"
                text="The person who set up Ratchet UI adds the first one."
            />
            <ErrorState error={problem} onRetry={() => undefined} />
            <ErrorState error={ApiProblem.noAnswer(null)} onRetry={() => undefined} retrying />
        </Specimen>
    );
}

function PopupSpecimens() {
    const toast = useToast();
    const [open, setOpen] = useState(false);
    return (
        <Specimen title="Popups and logos (page theme)">
            <div className={styles.row}>
                <Tooltip content="A transfer is already running">
                    <Button small aria-disabled="true">
                        Transfer leader
                    </Button>
                </Tooltip>
                <Button
                    small
                    onClick={() => {
                        toast.success("Topic created", "orders.eu is ready.");
                    }}
                >
                    Success toast
                </Button>
                <Button
                    small
                    onClick={() => {
                        toast.error("Could not remove the node", "The cluster refused it.");
                    }}
                >
                    Error toast
                </Button>
                <Button
                    small
                    onClick={() => {
                        setOpen(true);
                    }}
                >
                    Dialog
                </Button>
            </div>
            <ProviderButton href="#/dev/kit" name="GitHub" logo="github" />
            <Dialog
                open={open}
                onOpenChange={setOpen}
                title="Add a login method"
                actions={
                    <>
                        <Button
                            onClick={() => {
                                setOpen(false);
                            }}
                        >
                            Cancel
                        </Button>
                        <Button variant="primary">Add</Button>
                    </>
                }
            >
                <TextField label="Name" placeholder="Corp SSO" />
            </Dialog>
        </Specimen>
    );
}
