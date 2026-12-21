package com.github.veivel.commandr.core.history;

import com.github.veivel.commandr.Commandr;
import com.github.veivel.commandr.util.PlatformServices;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class FileHistoryManager implements HistoryManager {

    private static final int DEFAULT_SIZE_LIMIT = 1000;
    private static final String DEFAULT_RELATIVE_PATH =
        "config/chat_history.log";

    private Boolean isWritable = true;
    private List<String> data = new ArrayList<>(); // Newest first
    private Integer size = 0;
    private Integer sizeLimit;
    private FileWriter fileWriter;
    private File file;

    private List<String> load(File file) throws IOException {
        FileReader fileReader = new FileReader(file);
        try {
            List<String> lines = fileReader.readAllLines();
            fileReader.close();
            return lines;
        } catch (IOException e) {
            this.isWritable = false;
            this.fileWriter.close();
            fileReader.close();
            throw e;
        }
    }

    /**
     * Saves an a List of strings to log file by overwriting.
     *
     * @throws IOException
     */
    private void overwrite() throws IOException {
        if (!this.isWritable) {
            throw new FileSystemException(
                "This FileHistoryManager is not writable."
            );
        }

        try {
            if (this.fileWriter != null) {
                this.fileWriter.close();
            }
            this.fileWriter = new FileWriter(this.file);
            for (String line : this.data.reversed()) {
                // todo: move this.data
                line = line.replace("\n", "n"); // todo: string cleanup
                this.fileWriter.write(line + "\n");
                this.fileWriter.flush();
            }
        } catch (IOException e) {
            this.isWritable = false;
            this.fileWriter.close();
            throw e;
        }
    }

    /**
     * Saves a single line to log file by append.
     *
     * @param line
     * @throws IOException
     */
    private void saveLine(String line) throws IOException {
        if (!this.isWritable) {
            throw new FileSystemException(
                "This FileHistoryManager is not writable."
            );
        }

        try {
            line = line.replace("\n", "n");
            this.fileWriter.write(line + "\n");
            this.fileWriter.flush();
        } catch (IOException e) {
            this.isWritable = false;
            this.fileWriter.close();
            throw e;
        }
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
        this.sizeLimit = sizeLimit;
        Path gamePath = PlatformServices.PLATFORM_HELPER.getGamePath();
        Path filePath = gamePath.resolve(relativePath);
        this.file = new File(filePath.toString());

        try {
            this.file.createNewFile();
            if (!this.file.canWrite()) {
                throw new FileSystemException(
                    "Failed to init FileHistoryManager: File is not writable"
                );
            }

            // Save truncated data to disk
            List<String> data = load(this.file);
            this.fileWriter = new FileWriter(this.file);
            appendAllInMemory(data.reversed()); // File is oldest first to newest last
            overwrite();
        } catch (IOException e) {
            this.isWritable = false;
            this.size = 0;
            this.data = null;
            throw new IOException("Failed to init FileHistoryManager:", e);
        }
    }

    private void truncate() {
        this.data = this.data.subList(0, sizeLimit);
        this.size = sizeLimit;

        try {
            overwrite();
        } catch (IOException e) {
            Commandr.logger.error("Failed to truncate file");
            this.isWritable = false;
        }
    }

    @Override
    public void append(String message) {
        if (this.size >= 2 * sizeLimit) {
            truncate();
        }
        this.data.addFirst(message);
        this.size += 1;

        try {
            // Best effort attempt to persist line to disk
            saveLine(message);
        } catch (IOException e) {
            Commandr.logger.error("Failed to save line to file");
        }
    }

    private void appendAllInMemory(List<String> messages) {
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
    public void appendAll(List<String> messages) {
        appendAllInMemory(messages);

        try {
            // Best effort attempt to overwrite file to disk.
            overwrite();
        } catch (IOException e) {
            Commandr.logger.error("Failed to save line to file");
        }
    }

    @Override
    public HistorySearch search(String query) {
        return new InMemoryHistorySearch(query, this.data);
    }
}
