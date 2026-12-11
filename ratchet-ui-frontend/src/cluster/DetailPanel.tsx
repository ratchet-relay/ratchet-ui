import { X } from "lucide-react";
import { IconButton } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { Tabs, type Tab } from "../components/Tabs/Tabs";

interface DetailPanelProps {
    /** What is shown: "Node 10.0.4.13:7480". */
    title: string;
    tabs: readonly Tab[];
    /** The chosen tab; the page keeps it, so it stays while another row is chosen. */
    tab: string;
    onTab: (tab: string) => void;
    onClose: () => void;
}

/** The chosen row of a list, under the list: its title, Close, and its parts in tabs. */
export function DetailPanel({ title, tabs, tab, onTab, onClose }: DetailPanelProps) {
    const close = (
        <IconButton label="Close" size="small" variant="ghost" onClick={onClose}>
            <X aria-hidden="true" />
        </IconButton>
    );
    return (
        <Card title={title} actions={close}>
            <Tabs label={title} tabs={tabs} value={tab} onValueChange={onTab} />
        </Card>
    );
}
