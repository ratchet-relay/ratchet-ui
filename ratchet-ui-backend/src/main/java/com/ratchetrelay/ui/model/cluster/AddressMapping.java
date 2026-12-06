package com.ratchetrelay.ui.model.cluster;

import java.util.Objects;

/** An address a node advertises ({@code host:port}), and the one the UI dials instead. */
public final class AddressMapping {

    private final String from;
    private final String to;

    /**
     * @param from the advertised address
     * @param to the address dialled
     */
    public AddressMapping(String from, String to) {
        this.from = Objects.requireNonNull(from, "from");
        this.to = Objects.requireNonNull(to, "to");
    }

    /**
     * @return the advertised address
     */
    public String from() {
        return from;
    }

    /**
     * @return the address dialled
     */
    public String to() {
        return to;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AddressMapping m && m.from.equals(from) && m.to.equals(to);
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, to);
    }

    @Override
    public String toString() {
        return from + " -> " + to;
    }
}
