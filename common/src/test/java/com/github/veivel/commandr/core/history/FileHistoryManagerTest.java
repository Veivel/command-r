package com.github.veivel.commandr.core.history;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.veivel.commandr.util.common.PlatformHelper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class FileHistoryManagerTest {

    private static final String HISTORY_RELATIVE_PATH = "history.log";

    @TempDir
    Path gamePath;

    private Path historyPath;

    @BeforeEach
    void setUp() {
        historyPath = gamePath.resolve(HISTORY_RELATIVE_PATH);
        TestPlatformHelper.setGamePath(gamePath);
    }

    @AfterEach
    void tearDown() {
        TestPlatformHelper.setGamePath(null);
    }

    private FileHistoryManager createManager(int sizeLimit) throws IOException {
        return new FileHistoryManager(sizeLimit, HISTORY_RELATIVE_PATH);
    }

    private String readHistoryContents() throws IOException {
        return Files.readString(historyPath, StandardCharsets.UTF_8);
    }

    private void writeHistoryContents(String contents) throws IOException {
        Files.writeString(historyPath, contents, StandardCharsets.UTF_8);
    }

    private void assertHistoryLines(String... expectedOldestFirst)
        throws IOException {
        assertEquals(
            List.of(expectedOldestFirst),
            Files.readAllLines(historyPath, StandardCharsets.UTF_8)
        );
    }

    private static void assertHistory(
        FileHistoryManager history,
        String query,
        String... expectedNewestFirst
    ) {
        HistorySearch results = history.search(query);
        for (String expected : expectedNewestFirst) {
            assertEquals(expected, results.next());
        }
        assertNull(results.next());
    }

    private void replaceHistoryFileWithEmptyDirectory() throws IOException {
        Files.delete(historyPath);
        Files.createDirectory(historyPath);
    }

    private void restoreHistoryFile() throws IOException {
        Files.deleteIfExists(historyPath);
        Files.createFile(historyPath);
    }

    // Construction and validation

    @Test
    void constructorCreatesMissingFileAndStartsEmpty() throws IOException {
        assertFalse(Files.exists(historyPath));

        FileHistoryManager history = createManager(10);

        assertTrue(Files.isRegularFile(historyPath));
        assertEquals("", readHistoryContents());
        assertNull(history.search("x").next());
    }

    @Test
    void defaultConstructorTargetsConfigChatHistoryLogUnderGamePath()
        throws IOException {
        new FileHistoryManager();

        assertTrue(Files.isDirectory(gamePath.resolve("config")));
        assertTrue(
            Files.isRegularFile(gamePath.resolve("config/chat_history.log"))
        );
    }

    @Test
    void defaultConstructorUsesSizeLimitOf1000() throws IOException {
        FileHistoryManager history = new FileHistoryManager();
        for (int i = 1; i <= 2001; i++) {
            history.append(String.format("entry_%04d", i));
        }

        HistorySearch results = history.search("entry_");
        assertEquals("entry_2001", results.next());
        int count = 1;
        String oldest = null;
        String entry;
        while ((entry = results.next()) != null) {
            count++;
            oldest = entry;
        }

        assertEquals(1001, count);
        assertEquals("entry_1001", oldest);
        assertNull(history.search("entry_1000").next());
    }

    @Test
    void constructorRejectsSizeLimitZeroAndNegative() {
        assertThrows(IllegalArgumentException.class, () ->
            new FileHistoryManager(0, HISTORY_RELATIVE_PATH)
        );
        assertThrows(IllegalArgumentException.class, () ->
            new FileHistoryManager(-1, HISTORY_RELATIVE_PATH)
        );
        assertFalse(Files.exists(historyPath));
    }

    @Test
    void constructorCreatesMissingParentDirectories() throws IOException {
        FileHistoryManager history = new FileHistoryManager(
            10,
            "missing_dir/nested/h.log"
        );

        Path createdPath = gamePath.resolve("missing_dir/nested/h.log");
        assertTrue(Files.isRegularFile(createdPath));
        assertNull(history.search("").next());
    }

    @Test
    void constructorThrowsWhenParentPathIsARegularFile() throws IOException {
        Files.createFile(gamePath.resolve("blocker"));

        assertThrows(IOException.class, () ->
            new FileHistoryManager(10, "blocker/h.log")
        );
    }

    @Test
    void constructorThrowsWhenTargetIsADirectory() throws IOException {
        Files.createDirectory(historyPath);

        assertThrows(IOException.class, () -> createManager(10));
    }

    @Test
    @EnabledOnOs({ OS.MAC, OS.LINUX })
    void constructorThrowsWhenExistingFileIsNotWritable() throws IOException {
        Files.createFile(historyPath);
        assertTrue(historyPath.toFile().setWritable(false));
        try {
            assertThrows(IOException.class, () -> createManager(10));
        } finally {
            historyPath.toFile().setWritable(true);
        }
    }

    // Loading and reload

    @Test
    void reloadRestoresEntriesWithLastDiskLineAsNewest() throws IOException {
        writeHistoryContents("o\nm\nn\n");

        FileHistoryManager history = createManager(3);

        assertHistory(history, "", "n", "m", "o");
    }

    @Test
    void reloadTrimsOversizedFileToNewestSizeLimit() throws IOException {
        writeHistoryContents("one\ntwo\nthree\nfour\nfive\nsix\n");

        FileHistoryManager history = createManager(3);

        assertHistory(history, "", "six", "five", "four");
        assertHistoryLines("four", "five", "six");
    }

    @Test
    void reloadWithSmallerLimitKeepsNewestEntries() throws IOException {
        FileHistoryManager original = createManager(5);
        original.append("a");
        original.append("b");
        original.append("c");
        original.append("d");
        original.append("e");

        FileHistoryManager reloaded = createManager(2);

        assertHistory(reloaded, "", "e", "d");
        assertHistoryLines("d", "e");
    }

    @Test
    void appendedEntriesSurviveReloadInSameOrder() throws IOException {
        FileHistoryManager original = createManager(5);
        original.append("a");
        original.append("b");
        original.append("c");

        FileHistoryManager reloaded = createManager(5);

        assertHistory(reloaded, "", "c", "b", "a");
    }

    @Test
    void appendAllResultSurvivesReload() throws IOException {
        FileHistoryManager original = createManager(5);
        original.appendAll(List.of("x", "y", "z"));

        FileHistoryManager reloaded = createManager(5);

        assertHistory(reloaded, "", "x", "y", "z");
        assertHistoryLines("z", "y", "x");
    }

    @Test
    void emptyFileReloadsToEmptyHistory() throws IOException {
        Files.createFile(historyPath);
        FileHistoryManager history = createManager(5);

        assertNull(history.search("").next());

        history.append("after");
        assertHistory(history, "", "after");
        assertHistoryLines("after");
    }

    @Test
    void reloadDecodesEscapedLinesToOriginalEntries() throws IOException {
        writeHistoryContents("a\\nb\nc\\\\d\n");

        FileHistoryManager history = createManager(5);

        assertHistory(history, "", "c\\d", "a\nb");
    }

    // Append memory semantics

    @Test
    void appendAddsNewestEntryFirst() throws IOException {
        FileHistoryManager history = createManager(5);
        history.append("a");
        history.append("b");

        assertHistory(history, "", "b", "a");
    }

    @Test
    void appendCompactsOldestWhenThresholdReached() throws IOException {
        FileHistoryManager history = createManager(3);
        history.append("a");
        history.append("b");
        history.append("c");
        history.append("d");
        history.append("e");
        history.append("f");
        history.append("g");

        assertHistory(history, "", "g", "f", "e", "d");
        assertNull(history.search("c").next());
    }

    @Test
    void appendWithSizeLimitOneRetainsTwoNewestWithHysteresis()
        throws IOException {
        FileHistoryManager history = createManager(1);
        history.append("a");
        history.append("b");
        history.append("c");

        assertHistory(history, "", "c", "b");

        history.append("d");
        assertHistory(history, "", "d", "c");
    }

    @Test
    void repeatedAppendsCompactBackWithinTwiceLimit() throws IOException {
        FileHistoryManager history = createManager(3);
        history.append("a");
        history.append("b");
        history.append("c");
        history.append("d");
        history.append("e");
        history.append("f");
        history.append("g");
        history.append("h");
        history.append("i");
        history.append("j");

        assertHistory(history, "", "j", "i", "h", "g");
        assertNull(history.search("f").next());
    }

    @Test
    void appendNullMessageThrowsWithoutSideEffects() throws IOException {
        FileHistoryManager history = createManager(5);
        history.append("before");
        String contentsBefore = readHistoryContents();

        assertThrows(NullPointerException.class, () -> history.append(null));

        assertHistory(history, "", "before");
        assertEquals(contentsBefore, readHistoryContents());
    }

    @Test
    void appendEmptyStringIsRetainedAsEntry() throws IOException {
        FileHistoryManager history = createManager(5);
        history.append("");
        history.append("x");

        assertHistory(history, "", "x", "");
        assertHistoryLines("", "x");
    }

    // Append persistence

    @Test
    void appendWritesEntriesToDiskOldestFirst() throws IOException {
        FileHistoryManager history = createManager(5);
        history.append("a");
        history.append("b");
        history.append("c");

        assertHistoryLines("a", "b", "c");
    }

    @Test
    void appendCompactionReflectsEvictionOnDiskWithoutStaleLines()
        throws IOException {
        FileHistoryManager history = createManager(2);
        history.append("a");
        history.append("b");
        history.append("c");
        history.append("d");
        history.append("e");

        assertHistory(history, "", "e", "d", "c");
        assertHistoryLines("c", "d", "e");
    }

    @Test
    void appendedMultilineEntryOccupiesSingleEscapedLineOnDisk()
        throws IOException {
        FileHistoryManager history = createManager(5);

        history.append("first\nsecond");

        assertHistoryLines("first\\nsecond");
    }

    @Test
    void fileMirrorsMemoryAfterMixedAppendSequence() throws IOException {
        FileHistoryManager history = createManager(3);
        history.append("a");
        history.append("b");
        history.append("c");
        history.append("d");
        history.append("e");
        history.append("f");
        history.append("g");

        assertHistory(history, "", "g", "f", "e", "d");
        assertHistoryLines("d", "e", "f", "g");
    }

    // AppendAll

    @Test
    void appendAllTreatsInputAsNewestFirstOldestLast() throws IOException {
        FileHistoryManager history = createManager(5);

        history.appendAll(List.of("c", "b", "a"));

        assertHistory(history, "", "c", "b", "a");
    }

    @Test
    void appendAllAfterAppendOrdersNewestFirst() throws IOException {
        FileHistoryManager history = createManager(5);
        history.append("msg_old");

        history.appendAll(List.of("msg_newest", "msg_newer"));

        assertHistory(history, "msg_", "msg_newest", "msg_newer", "msg_old");
    }

    @Test
    void appendAllKeepsNewestEntriesWhenInputExceedsLimit() throws IOException {
        FileHistoryManager history = createManager(2);

        history.appendAll(List.of("e", "d", "c", "b", "a"));

        assertHistory(history, "", "e", "d");
    }

    @Test
    void appendAllEvictsOldestExistingWhenAtCapacity() throws IOException {
        FileHistoryManager history = createManager(3);
        history.append("a");
        history.append("b");
        history.append("c");

        history.appendAll(List.of("e", "d"));

        assertHistory(history, "", "e", "d", "c");
    }

    @Test
    void appendAllOverLimitInputReplacesOldestExistingEntirely()
        throws IOException {
        FileHistoryManager history = createManager(3);
        history.append("a");
        history.append("b");
        history.append("c");

        history.appendAll(List.of("z", "y", "x", "w", "v"));

        assertHistory(history, "", "z", "y", "x");
    }

    @Test
    void appendAllWithSizeLimitOneKeepsNewestOnly() throws IOException {
        FileHistoryManager history = createManager(1);

        history.appendAll(List.of("c", "b", "a"));

        assertHistory(history, "", "c");
        assertHistoryLines("c");
    }

    @Test
    void appendAllEmptyListLeavesHistoryAndFileUnchanged() throws IOException {
        FileHistoryManager history = createManager(5);
        history.append("before");
        String contentsBefore = readHistoryContents();

        history.appendAll(List.of());

        assertHistory(history, "", "before");
        assertEquals(contentsBefore, readHistoryContents());
    }

    @Test
    void appendAllNullListThrowsNPE() throws IOException {
        FileHistoryManager history = createManager(5);

        assertThrows(NullPointerException.class, () -> history.appendAll(null));
    }

    @Test
    void appendAllWithNullElementThrowsNPEWithoutPartialMutation()
        throws IOException {
        FileHistoryManager history = createManager(5);
        String contentsBefore = readHistoryContents();

        assertThrows(NullPointerException.class, () ->
            history.appendAll(Arrays.asList("a", null, "b"))
        );

        assertNull(history.search("").next());
        assertEquals(contentsBefore, readHistoryContents());
    }

    @Test
    void appendAllReplacesFileCompletelyWithoutStaleOrDuplicateLines()
        throws IOException {
        FileHistoryManager history = createManager(3);
        history.append("a");
        history.append("b");
        history.append("c");

        history.appendAll(List.of("e", "d"));

        assertHistoryLines("c", "d", "e");
    }

    // Search delegation

    @Test
    void searchIsCaseSensitiveOverReloadedHistory() throws IOException {
        writeHistoryContents("alpha old\nother\nalpha new\n");
        FileHistoryManager history = createManager(5);

        assertNull(history.search("ALPHA").next());
        assertHistory(history, "alpha", "alpha new", "alpha old");
    }

    @Test
    void searchPrevNextNavigationWorksOverPersistedHistory()
        throws IOException {
        FileHistoryManager original = createManager(5);
        original.append("a");
        original.append("b");
        original.append("c");
        FileHistoryManager reloaded = createManager(5);
        HistorySearch results = reloaded.search("");

        assertNull(results.prev());
        assertEquals("c", results.next());
        assertEquals("b", results.next());
        assertEquals("c", results.prev());
        assertEquals("b", results.next());
    }

    @Test
    void emptyQueryMatchesAllEntriesIncludingEmptyString() throws IOException {
        FileHistoryManager history = createManager(5);
        history.append("");
        history.append("something");

        assertHistory(history, "", "something", "");
    }

    @Test
    void searchSeesEntriesEvictedOnlyAfterCompaction() throws IOException {
        FileHistoryManager history = createManager(2);
        history.append("a");
        history.append("b");
        history.append("c");

        assertEquals("a", history.search("a").next());

        history.append("d");
        history.append("e");

        assertNull(history.search("a").next());
        assertHistory(history, "", "e", "d", "c");
    }

    // Escaping and encoding round-trips

    @Test
    void multilineEntryRoundTripsExactly() throws IOException {
        String entry = "first\nsecond";
        FileHistoryManager original = createManager(5);
        original.append(entry);

        FileHistoryManager reloaded = createManager(5);

        assertHistory(reloaded, "", entry);
    }

    @Test
    void carriageReturnAndCrLfEntriesRoundTrip() throws IOException {
        String carriageReturn = "a\rb";
        String crLf = "x\r\ny";
        FileHistoryManager original = createManager(5);
        original.append(carriageReturn);
        original.append(crLf);

        assertHistoryLines("a\\rb", "x\\r\\ny");
        FileHistoryManager reloaded = createManager(5);
        assertHistory(reloaded, "", crLf, carriageReturn);
    }

    @Test
    void backslashAndEscapeLookalikeTextRoundTrips() throws IOException {
        String literalEscape = "literal\\ntext";
        String windowsPath = "C:\\path";
        String trailingBackslash = "trailing\\";
        FileHistoryManager original = createManager(5);
        original.append(literalEscape);
        original.append(windowsPath);
        original.append(trailingBackslash);

        FileHistoryManager reloaded = createManager(5);

        assertHistory(
            reloaded,
            "",
            trailingBackslash,
            windowsPath,
            literalEscape
        );
    }

    @Test
    void combinedEscapesRoundTripAsSingleEntry() throws IOException {
        String entry = "mix\\of\nthings\r";
        FileHistoryManager original = createManager(5);
        original.append(entry);

        assertHistoryLines("mix\\\\of\\nthings\\r");
        FileHistoryManager reloaded = createManager(5);
        assertHistory(reloaded, "", entry);
    }

    @Test
    void nonAsciiUtf8EntriesRoundTrip() throws IOException {
        String entry = "héllo 日本語 👾";
        FileHistoryManager original = createManager(5);
        original.append(entry);

        assertHistoryLines(entry);
        FileHistoryManager reloaded = createManager(5);
        assertHistory(reloaded, "", entry);
    }

    // Best-effort failures and the sticky latch

    @Test
    void appendDoesNotThrowWhenWriteFailsAndMemoryKeepsWorking()
        throws IOException {
        FileHistoryManager history = createManager(5);
        replaceHistoryFileWithEmptyDirectory();
        try {
            assertDoesNotThrow(() -> history.append("m"));

            assertEquals("m", history.search("m").next());
        } finally {
            restoreHistoryFile();
        }
    }

    @Test
    void appendAllDoesNotThrowWhenRewriteFailsAndMemoryKeepsWorking()
        throws IOException {
        FileHistoryManager history = createManager(5);
        replaceHistoryFileWithEmptyDirectory();
        try {
            assertDoesNotThrow(() -> history.appendAll(List.of("y", "x")));

            assertHistory(history, "", "y", "x");
        } finally {
            restoreHistoryFile();
        }
    }

    @Test
    @Tag("latch")
    void memoryCompactsAtThresholdAfterWriteFailures() throws IOException {
        FileHistoryManager history = createManager(2);
        replaceHistoryFileWithEmptyDirectory();
        try {
            assertDoesNotThrow(() -> {
                history.append("seed");
                history.append("a");
                history.append("b");
                history.append("c");
            });

            assertHistory(history, "", "c", "b", "a", "seed");

            assertDoesNotThrow(() -> history.append("d"));

            assertHistory(history, "", "d", "c", "b");
        } finally {
            restoreHistoryFile();
        }
    }

    @Test
    @Tag("latch")
    void failedWriteLatchesAndSkipsDiskAfterWritabilityRestored()
        throws IOException {
        FileHistoryManager history = createManager(5);
        replaceHistoryFileWithEmptyDirectory();
        try {
            assertDoesNotThrow(() -> history.append("m"));
        } finally {
            restoreHistoryFile();
        }

        assertDoesNotThrow(() -> history.append("m2"));

        assertHistory(history, "", "m2", "m");
        assertEquals("", readHistoryContents());
    }

    @Test
    @Tag("latch")
    void latchIsPerInstanceAndFreshManagerPersistsAgain() throws IOException {
        FileHistoryManager latched = createManager(5);
        replaceHistoryFileWithEmptyDirectory();
        try {
            assertDoesNotThrow(() -> latched.append("latched"));
        } finally {
            restoreHistoryFile();
        }

        FileHistoryManager fresh = createManager(5);
        fresh.append("fresh");

        assertHistory(fresh, "", "fresh");
        assertHistoryLines("fresh");
    }

    public static class TestPlatformHelper implements PlatformHelper {

        private static Path gamePath;

        public TestPlatformHelper() {}

        public static void setGamePath(Path gamePath) {
            TestPlatformHelper.gamePath = gamePath;
        }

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
