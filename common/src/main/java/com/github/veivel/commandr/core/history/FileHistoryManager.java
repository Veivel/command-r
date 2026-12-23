package com.github.veivel.commandr.core.history;

import com.github.veivel.commandr.Commandr;
import com.github.veivel.commandr.util.PlatformServices;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class FileHistoryManager implements HistoryManager {

    private static final int DEFAULT_SIZE_LIMIT = 1000;
    private static final String DEFAULT_RELATIVE_PATH =
        "config/chat_history.log";

    private boolean isWritable = true;
    private final List<String> data = new ArrayList<>(); // Newest first
    private final int sizeLimit;
    private final int realThreshold;
    private final Path filePath;

    private List<String> load(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<String> decoded = new ArrayList<>(lines.size());
        for (String line : lines) {
            decoded.add(decodeLine(line));
        }
        return decoded;
    }

    private void appendLineToDisk(String line) throws IOException {
        Files.writeString(
            this.filePath,
            encodeLine(line) + "\n",
            StandardCharsets.UTF_8,
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND
        );
    }

    private void rewriteToDisk(List<String> lines) throws IOException {
        Path target = this.filePath;
        Path temp = target.resolveSibling(
            target.getFileName().toString() + ".tmp"
        );

        StringBuilder contents = new StringBuilder();
        for (String line : lines.reversed()) {
            // Oldest first on disk
            contents.append(encodeLine(line)).append('\n');
        }

        try {
            Files.writeString(
                temp,
                contents,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE
            );

            try {
                Files.move(
                    temp,
                    target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                );
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException cleanupFailure) {
                e.addSuppressed(cleanupFailure);
            }
            throw e;
        }
    }

    private static String encodeLine(String line) {
        return line
            .replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r");
    }

    private static String decodeLine(String line) {
        StringBuilder result = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && i + 1 < line.length()) {
                char next = line.charAt(++i);
                switch (next) {
                    case '\\' -> result.append('\\');
                    case 'n' -> result.append('\n');
                    case 'r' -> result.append('\r');
                    default -> result.append('\\').append(next);
                }
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    public FileHistoryManager() throws IOException {
        this(DEFAULT_SIZE_LIMIT, DEFAULT_RELATIVE_PATH);
    }

    public FileHistoryManager(int sizeLimit) throws IOException {
        this(sizeLimit, DEFAULT_RELATIVE_PATH);
    }

    public FileHistoryManager(String relativePath) throws IOException {
        this(DEFAULT_SIZE_LIMIT, relativePath);
    }

    public FileHistoryManager(int sizeLimit, String relativePath)
        throws IOException {
        if (sizeLimit <= 0) {
            throw new IllegalArgumentException(
                "sizeLimit must be greater than zero"
            );
        }
        this.sizeLimit = sizeLimit;
        this.realThreshold = 2 * sizeLimit;
        Path gamePath = PlatformServices.PLATFORM_HELPER.getGamePath(); // TODO: move out to constructor param
        this.filePath = gamePath.resolve(relativePath);

        try {
            Path parent = this.filePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (Files.notExists(this.filePath)) {
                Files.createFile(this.filePath);
            }
            if (!Files.isWritable(this.filePath)) {
                throw new FileSystemException(
                    "Failed to init FileHistoryManager: File is not writable"
                );
            }

            // Save truncated data to disk
            List<String> data = load(this.filePath);
            appendAllInMemory(data.reversed()); // File is oldest first to newest last
            rewriteToDisk(this.data);
        } catch (IOException e) {
            throw new IOException("Failed to init FileHistoryManager:", e);
        }
    }

    private void truncate() {
        while (this.data.size() > this.sizeLimit) {
            this.data.removeLast();
        }
    }

    @Override
    public void append(String message) {
        Objects.requireNonNull(message, "message");
        boolean truncated = false;
        if (this.data.size() >= this.realThreshold) {
            // Intentional design decision to ONLY truncate after reaching realThreshold
            // (2 x sizeLimit) to avoid overly frequent truncation on every append().
            truncate();
            truncated = true;
        }
        this.data.addFirst(message);

        if (!this.isWritable) {
            return;
        }
        try {
            if (truncated) {
                rewriteToDisk(this.data);
            } else {
                appendLineToDisk(message);
            }
        } catch (IOException e) {
            this.isWritable = false;
            Commandr.logger.error("Failed to save line to file", e);
        }
    }

    private void appendAllInMemory(List<String> messages) {
        // If too many messages to be appended, truncate `messages`
        if (messages.size() > this.sizeLimit) {
            messages = messages.subList(0, this.sizeLimit);
        }

        // If total size after append will be too large, truncate current data
        int totalSize = this.data.size() + messages.size();
        while (totalSize > this.sizeLimit) {
            this.data.removeLast();
            totalSize -= 1;
        }

        this.data.addAll(0, messages);
    }

    @Override
    public void appendAll(List<String> messages) {
        // `messages` is ordered correctly, newest first to oldest last.

        Objects.requireNonNull(messages, "messages");
        for (String message : messages) {
            Objects.requireNonNull(message, "message");
        }
        appendAllInMemory(messages);

        if (!this.isWritable) {
            return;
        }
        try {
            rewriteToDisk(this.data);
        } catch (IOException e) {
            this.isWritable = false;
            Commandr.logger.error("Failed to overwrite history file", e);
        }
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
