import { useQuery } from "@tanstack/react-query";
import { api, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import type { components } from "../api/schema.gen";

/** A cluster in the directory: what the UI stores, and the user's own certificate state there. */
export type ClusterItem = components["schemas"]["ClusterListItemResponse"];

/** One cluster as the UI stores it. */
export type ClusterDetail = components["schemas"]["ClusterResponse"];

/** The user's own certificate for a cluster. */
export type Certificate = components["schemas"]["CertificateResponse"];

/** A cluster's address mapping: an advertised address, and the one the UI dials. */
export type AddressMapping = components["schemas"]["AddressMappingRequest"];

/** The intermediate CA of an issued cluster: the active one, and a key waiting for its chain. */
export type Issuer = components["schemas"]["IssuerResponse"];

/** The prefix of every cluster query: invalidating it refreshes the list and every cluster. */
export const CLUSTERS_KEY = ["clusters"] as const;

/** Every cluster the user may see, read from the UI's own store: no cluster is called. */
export function useClusters() {
    return useQuery({
        queryKey: CLUSTERS_KEY,
        queryFn: () => read(api.GET("/api/clusters")),
    });
}

/** One cluster as the UI stores it. */
export function useCluster(id: number) {
    return useQuery({
        queryKey: [...CLUSTERS_KEY, id],
        queryFn: () => read(api.GET("/api/clusters/{id}", { params: { path: { id } } })),
    });
}

/** The user's own certificate for a cluster, or null when they have none there. */
export function useCertificate(id: number) {
    return useQuery({
        queryKey: [...CLUSTERS_KEY, id, "certificate"],
        queryFn: async () => {
            try {
                return await read(
                    api.GET("/api/clusters/{id}/certificate", { params: { path: { id } } }),
                );
            } catch (e) {
                if (e instanceof ApiProblem && e.is("notFound")) {
                    return null;
                }

                throw e;
            }
        },
    });
}

/** The intermediate CA of an issued cluster. */
export function useIssuer(id: number) {
    return useQuery({
        queryKey: [...CLUSTERS_KEY, id, "issuer"],
        queryFn: () => read(api.GET("/api/clusters/{id}/issuer", { params: { path: { id } } })),
    });
}

/** Where this UI may keep a new intermediate CA's key: the database, and a PKCS#11 token if set. */
export function useKeyStores() {
    return useQuery({
        queryKey: ["issuer-key-stores"],
        queryFn: () => read(api.GET("/api/clusters/issuer-key-stores")),
        staleTime: Infinity,
    });
}
