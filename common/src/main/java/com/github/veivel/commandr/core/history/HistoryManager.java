package com.github.veivel.commandr.core.history;

import java.util.List;

/**
 * A class that stores command and message history in newest-first order.
 * Delegates any search logic to the HistorySearch class.
 */
public interface HistoryManager {
    public void append(String message);

    /**
     * Prepends all messages as the newest entries. The list is ordered newest
     * first to oldest last, matching the order returned by search; the first
     * element becomes the newest entry.
     *
     * @param messages messages to append, ordered newest first
     */
    public void appendAll(List<String> messages);

    public HistorySearch search(String query);

    public int size();
}
