package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.client.AddressResolver;
import com.ratchetrelay.client.NodeAddress;
import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.TlsConfig;
import com.ratchetrelay.ui.config.ClientFactory;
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
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509KeyManager;

/**
 * The {@link ClientFactory} over the SDK: an {@link SSLContext} (TLS 1.3) over the key manager
 * given and a trust manager over the server CA (held in an in-memory store, never a file), for
 * {@link TlsConfig#fromSslContext}; the server identity is pinned (the SDK still checks it); the
 * address map becomes an {@link AddressResolver} (unmapped addresses are dialed as advertised). The
 * SDK's timeouts.
 */
public final class ClientFactoryImpl implements ClientFactory {

    @Override
    public RatchetClient connect(Cluster cluster, X509KeyManager keys) {
        RatchetClient.Builder builder =
                RatchetClient.builder()
                        .tls(TlsConfig.fromSslContext(sslContext(cluster, keys)))
                        .serverIdentity(cluster.serverIdentity())
                        .addressResolver(resolver(cluster.addressMap()));

        for (String node : cluster.nodes()) {
            builder.node(node);
        }

        return builder.build();
    }

    private static SSLContext sslContext(Cluster cluster, X509KeyManager keys) {
        try {
            TrustManagerFactory trust =
                    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trust.init(trustStore(cluster));
            SSLContext context = SSLContext.getInstance("TLSv1.3");
            context.init(new KeyManager[] {keys}, trust.getTrustManagers(), null);
            return context;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(
                    "cannot make the TLS context: " + e.getClass().getSimpleName());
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
