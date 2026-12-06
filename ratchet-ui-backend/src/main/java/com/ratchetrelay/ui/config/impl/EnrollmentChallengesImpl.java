package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.EnrollmentChallenges;
import com.ratchetrelay.ui.model.certificate.EnrollmentChallenge;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@link EnrollmentChallenges} in a map of queues, one per session, oldest first; a queue is
 * changed only inside the map's {@code compute}, so one session's calls do not race.
 */
public final class EnrollmentChallengesImpl implements EnrollmentChallenges {

    /** How long a challenge can be used. */
    public static final Duration LIFETIME = Duration.ofMinutes(5);

    /** The most challenges a session holds; a new one drops the oldest. */
    public static final int PER_SESSION = 3;

    /** The text's first line: the signature cannot be any other protocol's message. */
    public static final String FIRST_LINE = "ratchet-ui enrollment v1";

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final Map<String, Deque<EnrollmentChallenge>> bySession = new ConcurrentHashMap<>();
    private final Clock clock;
    private final SecureRandom random;

    /**
     * @param clock the clock
     * @param random the source of ids and nonces
     */
    public EnrollmentChallengesImpl(Clock clock, SecureRandom random) {
        this.clock = clock;
        this.random = random;
    }

    @Override
    public EnrollmentChallenge issue(String sessionId, long userId, long clusterId, String origin) {
        Instant now = clock.instant();
        String id = B64.encodeToString(bytes(16));
        String text =
                String.join(
                        "\n",
                        FIRST_LINE,
                        "origin: " + origin,
                        "user: " + userId,
                        "cluster: " + clusterId,
                        "challenge: " + id,
                        "nonce: " + B64.encodeToString(bytes(32)),
                        "issued: " + now.truncatedTo(ChronoUnit.SECONDS));
        EnrollmentChallenge made =
                new EnrollmentChallenge(
                        id,
                        sessionId,
                        userId,
                        clusterId,
                        text.getBytes(StandardCharsets.UTF_8),
                        now.plus(LIFETIME));
        bySession.compute(
                sessionId,
                (k, q) -> {
                    Deque<EnrollmentChallenge> queue = q == null ? new ArrayDeque<>() : q;
                    prune(queue, now);

                    while (queue.size() >= PER_SESSION) {
                        queue.removeFirst();
                    }

                    queue.addLast(made);
                    return queue;
                });
        return made;
    }

    @Override
    public Optional<EnrollmentChallenge> take(String sessionId, String challengeId) {
        Instant now = clock.instant();
        EnrollmentChallenge[] found = new EnrollmentChallenge[1];
        bySession.computeIfPresent(
                sessionId,
                (k, q) -> {
                    Iterator<EnrollmentChallenge> it = q.iterator();

                    while (it.hasNext()) {
                        EnrollmentChallenge c = it.next();

                        if (c.id().equals(challengeId)) {
                            found[0] = c;
                            it.remove();
                        }
                    }

                    prune(q, now);
                    return q.isEmpty() ? null : q;
                });
        return Optional.ofNullable(found[0]).filter(c -> !c.isExpired(now));
    }

    @Override
    public void drop(String sessionId) {
        bySession.remove(sessionId);
    }

    @Override
    public void dropUser(long userId, String keep) {
        for (String sessionId : bySession.keySet()) {
            if (sessionId.equals(keep)) {
                continue;
            }

            bySession.computeIfPresent(
                    sessionId,
                    (k, q) -> {
                        q.removeIf(c -> c.userId() == userId);
                        return q.isEmpty() ? null : q;
                    });
        }
    }

    @Override
    public int size() {
        int[] n = new int[1];

        for (String sessionId : bySession.keySet()) {
            bySession.computeIfPresent(
                    sessionId,
                    (k, q) -> {
                        n[0] += q.size();
                        return q;
                    });
        }

        return n[0];
    }

    private static void prune(Deque<EnrollmentChallenge> queue, Instant now) {
        queue.removeIf(c -> c.isExpired(now));
    }

    private byte[] bytes(int n) {
        byte[] b = new byte[n];
        random.nextBytes(b);
        return b;
    }
}
