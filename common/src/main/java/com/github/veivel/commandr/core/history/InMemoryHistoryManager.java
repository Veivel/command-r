package com.github.veivel.commandr.core.history;

import java.util.LinkedList;
import java.util.List;

public class InMemoryHistoryManager implements HistoryManager {

    private List<String> data; // Newest first
    private Integer size = 0;
    private Integer sizeLimit;

    public InMemoryHistoryManager() {
        int DEFAULT_SIZE_LIMIT = 100;
        this(DEFAULT_SIZE_LIMIT);
    }

    public InMemoryHistoryManager(Integer sizeLimit) {
        this.sizeLimit = sizeLimit;
        this.data = new LinkedList<String>();
    }

    @Override
    public void append(String message) {
        if (this.size >= sizeLimit) {
            this.data.removeLast();
            this.size -= 1;
        }
        this.data.addFirst(message);
        this.size += 1;
    }

    @Override
    public void appendAll(List<String> messages) {
        // `messages` is ordered correctly, newest first to oldest last.

        // If too many messages to be appended, truncate `messages`
        if (messages.size() > this.sizeLimit) {
            messages = messages.subList(0, this.sizeLimit);
        }
        // If total size after append will be too large, truncate current data
        int totalSize = this.size + messages.size();
        while (totalSize > this.sizeLimit) {
            this.data.removeLast();
            totalSize -= 1;
        }
        this.data.addAll(0, messages);
        this.size = totalSize;
    }

    @Override
    public HistorySearch search(String query) {
        return new InMemoryHistorySearch(query, this.data);
    }

    @Override
    public int size() {
        return this.data.size();
    }
}
