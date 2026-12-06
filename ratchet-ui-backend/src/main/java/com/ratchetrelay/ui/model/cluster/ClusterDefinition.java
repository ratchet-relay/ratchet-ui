package com.ratchetrelay.ui.model.cluster;

import com.ratchetrelay.ui.support.ClusterChecks;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What defines a cluster entry, as a caller gives it: name, nodes to dial ({@code host:port}, in
 * order), the server CA (PEM), the identity a node must present (a SPIFFE pattern; left out, set
 * from the trust domain when given, else from the adder's certificate), the trust domain
 * (optional), and the address map. Checked by {@link ClusterChecks}.
 */
public final class ClusterDefinition {

    private final String name;
    private final List<String> nodes;
    private final String serverCa;
    private final String serverIdentity;
    private final String trustDomain;
    private final List<AddressMapping> addressMap;

    private ClusterDefinition(Builder b) {
        this.name = Objects.requireNonNull(b.name, "name");
        this.nodes = List.copyOf(b.nodes);
        this.serverCa = Objects.requireNonNull(b.serverCa, "serverCa");
        this.serverIdentity = b.serverIdentity;
        this.trustDomain = b.trustDomain;
        this.addressMap = List.copyOf(b.addressMap);
    }

    /**
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return a builder holding this definition's values
     */
    public Builder toBuilder() {
        return new Builder()
                .name(name)
                .nodes(nodes)
                .serverCa(serverCa)
                .serverIdentity(serverIdentity)
                .trustDomain(trustDomain)
                .addressMap(addressMap);
    }

    /**
     * @return the name
     */
    public String name() {
        return name;
    }

    /**
     * @return the nodes, {@code host:port}, in order
     */
    public List<String> nodes() {
        return nodes;
    }

    /**
     * @return the server CA, PEM
     */
    public String serverCa() {
        return serverCa;
    }

    /**
     * @return the server identity pattern, empty when left out
     */
    public Optional<String> serverIdentity() {
        return Optional.ofNullable(serverIdentity);
    }

    /**
     * @return the trust domain of the cluster's IDs, such as {@code example.org}; empty when left
     *     out
     */
    public Optional<String> trustDomain() {
        return Optional.ofNullable(trustDomain);
    }

    /**
     * @return the address map
     */
    public List<AddressMapping> addressMap() {
        return addressMap;
    }

    @Override
    public String toString() {
        return "ClusterDefinition{" + name + ", " + nodes + "}";
    }

    /** Builds a {@link ClusterDefinition}. */
    public static final class Builder {

        private String name;
        private List<String> nodes = new ArrayList<>();
        private String serverCa;
        private String serverIdentity;
        private String trustDomain;
        private List<AddressMapping> addressMap = new ArrayList<>();

        private Builder() {}

        /**
         * @param value the name
         * @return this builder
         */
        public Builder name(String value) {
            this.name = value;
            return this;
        }

        /**
         * @param value the nodes, {@code host:port}
         * @return this builder
         */
        public Builder nodes(List<String> value) {
            this.nodes = new ArrayList<>(value);
            return this;
        }

        /**
         * @param value the server CA, PEM
         * @return this builder
         */
        public Builder serverCa(String value) {
            this.serverCa = value;
            return this;
        }

        /**
         * @param value the server identity pattern, or null to set it from the certificate
         * @return this builder
         */
        public Builder serverIdentity(String value) {
            this.serverIdentity = value;
            return this;
        }

        /**
         * @param value the trust domain, or null
         * @return this builder
         */
        public Builder trustDomain(String value) {
            this.trustDomain = value;
            return this;
        }

        /**
         * @param value the address map
         * @return this builder
         */
        public Builder addressMap(List<AddressMapping> value) {
            this.addressMap = new ArrayList<>(value);
            return this;
        }

        /**
         * @return the definition
         */
        public ClusterDefinition build() {
            return new ClusterDefinition(this);
        }
    }
}
