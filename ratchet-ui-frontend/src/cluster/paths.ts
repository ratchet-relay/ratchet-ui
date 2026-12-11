/** The Nodes list with a node chosen, under the cluster's base (`/c/1`). */
export function nodePath(base: string, id: number): string {
    return `${base}/nodes?${new URLSearchParams({ node: String(id) }).toString()}`;
}

/** The Groups list with a group chosen. */
export function groupPath(base: string, name: string): string {
    return `${base}/groups?${new URLSearchParams({ group: name }).toString()}`;
}

/** A topic's page. */
export function topicPath(base: string, name: string): string {
    return `${base}/topics/${encodeURIComponent(name)}`;
}
