package com.github.veivel.commandr.core.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.veivel.commandr.util.common.PlatformHelper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileHistoryManagerTest {

    private static final String HISTORY_FILE = "chat_history.log";

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        TestPlatformHelper.gamePath = tempDir;
    }

    private FileHistoryManager newManager() throws IOException {
        return new FileHistoryManager(HISTORY_FILE);
    }

    private FileHistoryManager newManager(int sizeLimit) throws IOException {
        return new FileHistoryManager(sizeLimit, HISTORY_FILE);
    }

    private Path historyPath() {
        return tempDir.resolve(HISTORY_FILE);
    }

    @Test
    void searchOnEmptyHistoryReturnsNull() throws IOException {
        FileHistoryManager history = newManager();

        HistorySearch searchResult = history.search("something");

        assertNull(searchResult.next());
    }

    @Test
    void newManagerCreatesEmptyHistoryFile() throws IOException {
        FileHistoryManager history = newManager();

        assertTrue(Files.exists(historyPath()));
        assertEquals(0, Files.size(historyPath()));
        assertNull(history.search("").next());
    }

    @Test
    void existingEmptyFileInitializesEmptyHistory() throws IOException {
        Files.createFile(historyPath());

        FileHistoryManager history = newManager();

        assertTrue(Files.exists(historyPath()));
        assertEquals(0, Files.size(historyPath()));
        assertNull(history.search("something").next());
    }

    @Test
    void defaultConstructorsUseConfigChatHistoryLogPath() throws IOException {
        Files.createDirectories(tempDir.resolve("config"));

        FileHistoryManager history = new FileHistoryManager();
        history.append("item_a");

        Path defaultPath = tempDir.resolve("config/chat_history.log");
        assertTrue(Files.exists(defaultPath));
        assertEquals(List.of("item_a"), Files.readAllLines(defaultPath));
        assertEquals("item_a", history.search("item_").next());

        FileHistoryManager limited = new FileHistoryManager(5);
        assertEquals("item_a", limited.search("item_").next());
    }

    @Test
    void appendStoresNewestFirst() throws IOException {
        FileHistoryManager history = newManager();
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");

        HistorySearch result = history.search("item_");

        assertEquals("item_c", result.next());
        assertEquals("item_b", result.next());
        assertEquals("item_a", result.next());
        assertNull(result.next());
    }

    @Test
    void prefixSearchReturnsNewestMatchingEntry() throws IOException {
        FileHistoryManager history = newManager();
        history.append("something is not wrong");
        history.append("something is wrong");

        HistorySearch searchResult = history.search("somethi");

        assertEquals("something is wrong", searchResult.next());
    }

    @Test
    void partialSearchReturnsNewestMatchingEntry() throws IOException {
        FileHistoryManager history = newManager();
        history.append("something is not wrong");
        history.append("something is wrong");

        HistorySearch searchResult = history.search("ron");

        assertEquals("something is wrong", searchResult.next());
        assertEquals("something is not wrong", searchResult.next());
        assertNull(searchResult.next());
    }

    @Test
    void emptyQueryMatchesAllEntriesIncludingEmptyString()
        throws IOException {
        FileHistoryManager history = newManager();
        history.append("");
        history.append("something");
        history.append("another thing");

        HistorySearch searchResult = history.search("");

        assertEquals("another thing", searchResult.next());
        assertEquals("something", searchResult.next());
        assertEquals("", searchResult.next());
        assertNull(searchResult.next());
    }

    @Test
    void searchIsCaseSensitive() throws IOException {
        FileHistoryManager history = newManager();
        history.append("something is wrong");

        HistorySearch searchResult = history.search("SOMETHING");

        assertNull(searchResult.next());
    }

    @Test
    void searchFiltersOutNonMatchingEntries() throws IOException {
        FileHistoryManager history = newManager();
        history.append("something is not wrong");
        history.append("this shouldn't match");
        history.append("something is wrong");
        history.append("this shouldn't match either");
        history.append("something");
        history.append("somethingi");
        history.append("something nice");
        history.append("eat something ice");
        history.append("eat something nice please");

        HistorySearch searchResult = history.search("something i");

        assertEquals("eat something ice", searchResult.next());
        assertEquals("something is wrong", searchResult.next());
        assertEquals("something is not wrong", searchResult.next());
        assertNull(searchResult.next());
    }

    @Test
    void prevReturnsNullBeforeAnyNextCall() throws IOException {
        FileHistoryManager history = newManager();
        history.append("something");

        HistorySearch searchResult = history.search("something");

        assertNull(searchResult.prev());
    }

    @Test
    void nextResumesCorrectlyAfterPrevWalksBackToStart()
        throws IOException {
        FileHistoryManager history = newManager();
        history.append("x");
        history.append("a1");
        history.append("x");
        history.append("a2");
        history.append("x");
        history.append("a3");
        history.append("x");

        HistorySearch searchResult = history.search("a");

        assertEquals("a3", searchResult.next());
        assertEquals("a2", searchResult.next());
        assertEquals("a1", searchResult.next());
        assertNull(searchResult.next());

        assertEquals("a2", searchResult.prev());
        assertEquals("a3", searchResult.prev());
        assertNull(searchResult.prev());

        assertEquals("a2", searchResult.next());
        assertEquals("a1", searchResult.next());
        assertNull(searchResult.next());
    }

    @Test
    void searchDoesNotDedupeResults() throws IOException {
        FileHistoryManager history = newManager();
        history.append("something 2");
        history.append("x");
        history.append("something 1");
        history.append("x");
        history.append("something 1");
        history.append("x");
        history.append("something 1");
        history.append("something 3");
        history.append("x");

        HistorySearch searchResult = history.search("methi");

        assertEquals("something 3", searchResult.next());
        assertEquals("something 1", searchResult.next());
        assertEquals("something 1", searchResult.next());
        assertEquals("something 1", searchResult.next());
        assertEquals("something 2", searchResult.next());
        assertNull(searchResult.next());
    }

    @Test
    void searchReturnsNullWhenExhausted() throws IOException {
        FileHistoryManager history = newManager();
        history.append("x");
        history.append("xz");
        history.append("y");
        history.append("z");

        HistorySearch searchResult = history.search("z");

        assertEquals("z", searchResult.next());
        assertEquals("xz", searchResult.next());
        assertNull(searchResult.next());
        assertNull(searchResult.next());
    }

    @Test
    void persistedFileContainsAppendedEntriesOldestFirst()
        throws IOException {
        FileHistoryManager history = newManager();
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");

        assertEquals(
            List.of("item_a", "item_b", "item_c"),
            Files.readAllLines(historyPath())
        );
    }

    @Test
    void reloadedManagerReadsPersistedHistoryNewestFirst()
        throws IOException {
        FileHistoryManager history = newManager();
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");

        FileHistoryManager reloaded = newManager();
        HistorySearch result = reloaded.search("item_");

        assertEquals("item_c", result.next());
        assertEquals("item_b", result.next());
        assertEquals("item_a", result.next());
        assertNull(result.next());
    }

    @Test
    void newManagerLoadsExistingFileNewestFirst() throws IOException {
        Files.write(
            historyPath(),
            List.of("item_a", "item_b", "item_c")
        );

        FileHistoryManager history = newManager();
        HistorySearch result = history.search("item_");

        assertEquals("item_c", result.next());
        assertEquals("item_b", result.next());
        assertEquals("item_a", result.next());
        assertNull(result.next());
    }

    @Test
    void loadingExistingFileRewritesDiskNewestFirst() throws IOException {
        // Documents current production behavior: the constructor calls
        // overwrite() with in-memory (newest-first) data, so a second load
        // reverses the previous load's order.
        Files.write(
            historyPath(),
            List.of("item_a", "item_b", "item_c")
        );

        newManager();

        assertEquals(
            List.of("item_c", "item_b", "item_a"),
            Files.readAllLines(historyPath())
        );
    }

    @Test
    void reloadingTwiceReversesLoadedHistoryOrder() throws IOException {
        // Documents current production behavior: each constructor rewrites
        // the file in newest-first order, so the next load reverses it again.
        FileHistoryManager first = newManager();
        first.append("item_a");
        first.append("item_b");
        first.append("item_c");

        FileHistoryManager second = newManager();
        HistorySearch secondResult = second.search("item_");
        assertEquals("item_c", secondResult.next());
        assertEquals("item_b", secondResult.next());
        assertEquals("item_a", secondResult.next());

        FileHistoryManager third = newManager();
        HistorySearch thirdResult = third.search("item_");
        assertEquals("item_a", thirdResult.next());
        assertEquals("item_b", thirdResult.next());
        assertEquals("item_c", thirdResult.next());
        assertNull(thirdResult.next());
    }

    @Test
    void historyIsTruncatedWhenLoadedFromLargerFile() throws IOException {
        Files.write(
            historyPath(),
            List.of("item_a", "item_b", "item_c", "item_d", "item_e")
        );

        FileHistoryManager history = newManager(3);
        HistorySearch result = history.search("item_");

        assertEquals("item_e", result.next());
        assertEquals("item_d", result.next());
        assertEquals("item_c", result.next());
        assertNull(result.next());
    }

    @Test
    void loadingOversizedFilePersistsTruncatedEntries() throws IOException {
        Files.write(
            historyPath(),
            List.of("item_a", "item_b", "item_c", "item_d", "item_e")
        );

        newManager(3);

        List<String> lines = Files.readAllLines(historyPath());
        assertEquals(3, lines.size());
        assertEquals(
            Set.of("item_c", "item_d", "item_e"),
            new HashSet<>(lines)
        );
    }

    @Test
    void appendAllKeepsInputOrderAtFront() throws IOException {
        // Current behavior diverges from InMemoryHistoryManager, which treats
        // the input as oldest-first and reverses it.
        FileHistoryManager history = newManager();
        history.append("msg_old");
        history.appendAll(List.of("msg_newer", "msg_newest"));

        HistorySearch result = history.search("msg_");

        assertEquals("msg_newer", result.next());
        assertEquals("msg_newest", result.next());
        assertEquals("msg_old", result.next());
        assertNull(result.next());
    }

    @Test
    void appendAllFromEmptyFileWritesInputOrderToDisk() throws IOException {
        FileHistoryManager history = newManager();
        history.appendAll(List.of("item_a", "item_b"));

        assertEquals(
            List.of("item_a", "item_b"),
            Files.readAllLines(historyPath())
        );
        HistorySearch result = history.search("item_");
        assertEquals("item_a", result.next());
        assertEquals("item_b", result.next());
        assertNull(result.next());
    }

    @Test
    void appendAllOverLimitKeepsFirstEntries() throws IOException {
        // Current behavior keeps the first sizeLimit input items, whereas
        // InMemoryHistoryManager keeps the last sizeLimit (newest) items.
        FileHistoryManager history = newManager(2);
        history.appendAll(
            List.of("item_oldest", "item_middle", "item_newest")
        );

        HistorySearch result = history.search("item_");

        assertEquals("item_oldest", result.next());
        assertEquals("item_middle", result.next());
        assertNull(result.next());
    }

    @Test
    void appendAllEvictsOldestExistingEntries() throws IOException {
        FileHistoryManager history = newManager(3);
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");
        history.appendAll(List.of("item_d", "item_e"));

        HistorySearch result = history.search("item_");

        assertEquals("item_d", result.next());
        assertEquals("item_e", result.next());
        assertEquals("item_c", result.next());
        assertNull(result.next());
    }

    @Test
    void appendAllAfterAppendLeavesDuplicateLinesOnDisk()
        throws IOException {
        // Documents current production behavior: overwrite() writes from the
        // current FileWriter position instead of truncating/rewinding.
        FileHistoryManager history = newManager();
        history.append("item_old");
        history.appendAll(List.of("item_newer", "item_newest"));

        assertEquals(
            List.of("item_old", "item_newer", "item_newest", "item_old"),
            Files.readAllLines(historyPath())
        );
    }

    @Test
    void appendRetainsEntriesUntilTwiceSizeLimit() throws IOException {
        // Current behavior allows up to 2 * sizeLimit entries, unlike
        // InMemoryHistoryManager which evicts at sizeLimit.
        FileHistoryManager history = newManager(3);
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");
        history.append("item_d");

        HistorySearch result = history.search("item_");

        assertEquals("item_d", result.next());
        assertEquals("item_c", result.next());
        assertEquals("item_b", result.next());
        assertEquals("item_a", result.next());
        assertNull(result.next());
    }

    @Test
    void appendTruncatesWhenSizeReachesTwiceLimit() throws IOException {
        // After truncation, append adds one new entry, leaving sizeLimit + 1.
        FileHistoryManager history = newManager(3);
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");
        history.append("item_d");
        history.append("item_e");
        history.append("item_f");
        history.append("item_g");

        HistorySearch result = history.search("item_");

        assertEquals("item_g", result.next());
        assertEquals("item_f", result.next());
        assertEquals("item_e", result.next());
        assertEquals("item_d", result.next());
        assertNull(result.next());
    }

    @Test
    void appendRepeatedTruncationsKeepNewestLimitPlusOne()
        throws IOException {
        FileHistoryManager history = newManager(3);
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");
        history.append("item_d");
        history.append("item_e");
        history.append("item_f");
        history.append("item_g");
        history.append("item_h");
        history.append("item_i");
        history.append("item_j");

        HistorySearch result = history.search("item_");

        assertEquals("item_j", result.next());
        assertEquals("item_i", result.next());
        assertEquals("item_h", result.next());
        assertEquals("item_g", result.next());
        assertNull(result.next());
    }

    @Test
    void appendWithSizeLimitOfOneKeepsTwoNewestEntries()
        throws IOException {
        // Current behavior keeps 2 entries with sizeLimit=1 because truncate
        // runs before the new entry is added.
        FileHistoryManager history = newManager(1);
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");

        HistorySearch result = history.search("item_");

        assertEquals("item_c", result.next());
        assertEquals("item_b", result.next());
        assertNull(result.next());

        history.append("item_d");
        HistorySearch afterAppend = history.search("item_");

        assertEquals("item_d", afterAppend.next());
        assertEquals("item_c", afterAppend.next());
        assertNull(afterAppend.next());
    }

    @Test
    void appendTruncationDoesNotTruncatePersistedFile() throws IOException {
        // Documents current production behavior: overwrite() appends the
        // truncated data to the existing file contents instead of replacing.
        FileHistoryManager history = newManager(2);
        history.append("item_a");
        history.append("item_b");
        history.append("item_c");
        history.append("item_d");
        history.append("item_e");

        HistorySearch result = history.search("item_");
        assertEquals("item_e", result.next());
        assertEquals("item_d", result.next());
        assertEquals("item_c", result.next());
        assertNull(result.next());

        assertEquals(
            List.of(
                "item_a",
                "item_b",
                "item_c",
                "item_d",
                "item_d",
                "item_c",
                "item_e"
            ),
            Files.readAllLines(historyPath())
        );
    }

    @Test
    void appendWithNewlineKeepsRawMessageInMemory() throws IOException {
        FileHistoryManager history = newManager();
        history.append("line1\nline2");

        HistorySearch result = history.search("line1");

        assertEquals("line1\nline2", result.next());
        assertNull(result.next());
    }

    @Test
    void appendWithNewlineWritesSanitizedSingleLineToFile()
        throws IOException {
        FileHistoryManager history = newManager();
        history.append("line1\nline2");

        assertEquals(
            List.of("line1nline2"),
            Files.readAllLines(historyPath())
        );
    }

    @Test
    void appendWithNewlineReloadsSanitizedMessage() throws IOException {
        FileHistoryManager history = newManager();
        history.append("line1\nline2");

        FileHistoryManager reloaded = newManager();
        assertNull(reloaded.search("line1\nline2").next());

        HistorySearch result = reloaded.search("line1");
        assertEquals("line1nline2", result.next());
        assertNull(result.next());
    }

    @Test
    void appendAllWithNewlineWritesSanitizedSingleLineToFile()
        throws IOException {
        FileHistoryManager history = newManager();
        history.appendAll(List.of("line1\nline2"));

        assertEquals("line1\nline2", history.search("line1").next());
        assertEquals(
            List.of("line1nline2"),
            Files.readAllLines(historyPath())
        );

        FileHistoryManager reloaded = newManager();
        assertEquals("line1nline2", reloaded.search("line1").next());
    }

    @Test
    void nonWritableFileThrowsIOExceptionOnConstruction()
        throws IOException {
        Files.write(historyPath(), List.of("item_a"));
        assertTrue(historyPath().toFile().setWritable(false));
        try {
            IOException exception = assertThrows(
                IOException.class,
                () -> newManager()
            );
            assertNotNull(exception.getCause());
            assertEquals(
                List.of("item_a"),
                Files.readAllLines(historyPath())
            );
        } finally {
            historyPath().toFile().setWritable(true);
        }
    }

    @Test
    void invalidParentPathThrowsIOExceptionOnConstruction() {
        IOException exception = assertThrows(
            IOException.class,
            () -> new FileHistoryManager(10, "missing_dir/chat_history.log")
        );
        assertNotNull(exception.getCause());
    }

    public static final class TestPlatformHelper implements PlatformHelper {

        static volatile Path gamePath;

        @Override
        public String getPlatformName() {
            return "test";
        }

        @Override
        public boolean isModLoaded(String modId) {
            return false;
        }

        @Override
        public Path getGamePath() {
            return gamePath;
        }
    }
}
