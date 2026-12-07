package com.ratchetrelay.ui.dto.common;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One page of a list. {@code next}: what to pass for the next page ({@code after} or {@code
 * before}, as the list says), null when this page is the last.
 *
 * @param items the items
 * @param next where the next page starts, or null
 * @param <T> the items' type
 */
public record PageResponse<T>(List<T> items, @Nullable Long next) {}
