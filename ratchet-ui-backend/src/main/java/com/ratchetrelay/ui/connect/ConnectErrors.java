package com.ratchetrelay.ui.connect;

import com.ratchetrelay.client.exception.ConnectionException;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.client.exception.TlsException;
import com.ratchetrelay.ui.api.RefusedException;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Maps the SDK's connection failures to the UI's answers: TLS failures 422 {@code tls-refused}, a
 * timeout 504 {@code timeout}, any other connection failure 502 {@code connection-failed}. The
 * SDK's message (addresses, never a key) goes to the log with the cluster and user only. Other SDK
 * exceptions pass through.
 */
public final class ConnectErrors {

    private static final Logger LOG = LoggerFactory.getLogger(ConnectErrors.class);

    private ConnectErrors() {}

    /**
     * The answer for an SDK exception.
     *
     * @param e the exception
     * @param clusterId the cluster, for the log (0 for one not saved yet)
     * @param userId the user, for the log
     * @return a {@link RefusedException} for a connection failure, else {@code e}
     */
    public static RuntimeException map(RatchetException e, long clusterId, long userId) {
        if (e instanceof TlsException) {
            LOG.info(
                    "TLS with cluster {} as user {} failed: {}", clusterId, userId, e.getMessage());
            return new RefusedException(
                    RefusedException.Reason.TLS_REFUSED,
                    "the TLS handshake failed: the cluster "
                            + "refused this certificate (is it signed by a CA the cluster trusts?), or the server's certificate "
                            + "does not match the server CA and identity given");
        }

        if (e instanceof ConnectionException) {
            if (timedOut(e)) {
                LOG.info("Cluster {} timed out for user {}: {}", clusterId, userId, e.getMessage());
                return new RefusedException(
                        RefusedException.Reason.TIMEOUT, "the cluster did not answer in time");
            }

            LOG.info("Cannot reach cluster {} as user {}: {}", clusterId, userId, e.getMessage());
            return new RefusedException(
                    RefusedException.Reason.CONNECTION_FAILED,
                    "no node of the cluster could be " + "reached");
        }

        return e;
    }

    private static boolean timedOut(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SocketTimeoutException || t instanceof TimeoutException) {
                return true;
            }
        }

        return false;
    }
}
