package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.client.AddressResolver;
import com.ratchetrelay.client.NodeAddress;
import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.TlsConfig;
import com.ratchetrelay.ui.config.ClientFactory;
import com.ratchetrelay.ui.model.certificate.ClientKey;
import com.ratchetrelay.ui.model.cluster.AddressMapping;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.support.ClusterChecks;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@link ClientFactory} over the SDK: the key and chain, and the server CA, go into in-memory
 * PKCS#12 stores (never a file) for {@link TlsConfig#fromKeyStore}; the server identity is pinned;
 * the address map becomes an {@link AddressResolver} (unmapped addresses are dialled as
 * advertised). The SDK's timeouts.
 */
public final class ClientFactoryImpl implements ClientFactory {

    private static final char[] NO_PASSWORD = new char[0];

    @Override
    public RatchetClient connect(Cluster cluster, ClientKey key) {
        RatchetClient.Builder builder =
                RatchetClient.builder()
                        .tls(
                                TlsConfig.fromKeyStore(
                                        keyStore(key), NO_PASSWORD, trustStore(cluster)))
                        .serverIdentity(
                                cluster.serverIdentity()
                                        .orElseThrow(() ->
                                                new IllegalStateException(
                                                        "cluster "
                                                                + cluster.id()
                                                                + " has no server identity yet")))
                        .addressResolver(resolver(cluster.addressMap()));

        for (String node : cluster.nodes()) {
            builder.node(node);
        }

        return builder.build();
    }

    private static KeyStore keyStore(ClientKey key) {
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setKeyEntry(
                    "client",
                    key.privateKey(),
                    NO_PASSWORD,
                    key.chain().toArray(new X509Certificate[0]));
            return store;
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException(
                    "cannot hold the key in memory: " + e.getClass().getSimpleName());
        }
    }

    private static KeyStore trustStore(Cluster cluster) {
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            List<X509Certificate> cas = ClusterChecks.serverCas(cluster.serverCa());

            for (int i = 0; i < cas.size(); i++) {
                store.setCertificateEntry("ca-" + i, cas.get(i));
            }

            return store;
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException(
                    "cannot hold the server CA in memory: " + e.getClass().getSimpleName());
        }
    }

    private static AddressResolver resolver(List<AddressMapping> map) {
        if (map.isEmpty()) {
            return AddressResolver.identity();
        }

        Map<NodeAddress, NodeAddress> to = new HashMap<>();

        for (AddressMapping m : map) {
            to.put(NodeAddress.parse(m.from()), NodeAddress.parse(m.to()));
        }

        return advertised -> to.getOrDefault(advertised, advertised);
    }
}
