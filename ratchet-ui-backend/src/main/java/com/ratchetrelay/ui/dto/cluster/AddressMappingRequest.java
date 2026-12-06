package com.ratchetrelay.ui.dto.cluster;

/**
 * One address mapping.
 *
 * @param from the advertised address
 * @param to the address dialled
 */
public record AddressMappingRequest(String from, String to) {}
