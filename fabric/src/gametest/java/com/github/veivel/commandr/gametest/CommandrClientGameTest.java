package com.github.veivel.commandr.gametest;

import com.github.veivel.commandr.core.MixinRelay;
import com.github.veivel.commandr.core.history.FileHistoryManager;
import com.github.veivel.commandr.core.history.HistoryManager;
import com.github.veivel.commandr.gametest.mixin.CommandSuggestionsTestAccessor;
import com.github.veivel.commandr.gametest.mixin.SuggestionsListTestAccessor;
import com.github.veivel.commandr.mixin.ChatScreenAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.suggestion.Suggestion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.screens.ChatScreen;

public class CommandrClientGameTest implements FabricClientGameTest {

    private static final String HISTORY_FILE = "config/chat_history.log";
    private static final String ALPHA_ONE = "commandr gametest alpha one";
    private static final String ALPHA_TWO = "commandr gametest alpha two";
    private static final String BETA_THREE = "commandr gametest beta three";
    private static final String VERSION_HISTORY = "/version from history";
    private static final List<String> SEEDED_MESSAGES = List.of(
        ALPHA_ONE,
        ALPHA_TWO,
        VERSION_HISTORY,
        BETA_THREE
    );

    @Override
    public void runTest(ClientGameTestContext context) {
        Path gameDir = FabricLoader.getInstance().getGameDir();
        Path historyFile = gameDir.resolve(HISTORY_FILE);
        log("Game directory: " + gameDir);
        log("History file: " + historyFile);

        assertTrue(Files.isRegularFile(historyFile), "history file must exist before tests run: " + historyFile);
        assertEquals(List.of(), readLines(historyFile), "history file must start empty in a fresh run dir");
        assertEquals(0, onClient(context, c -> MixinRelay.historyManager.size()), "history memory must start empty");
        assertTrue(MixinRelay.historyManager instanceof FileHistoryManager, "expected file-backed history manager");
        assertTrue(FabricLoader.getInstance().isModLoaded("commandr-gametest"), "gametest mod must be loaded");

        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getClientLevel().waitForChunksRender();
            context.waitForScreen(null);

            submitChatMessage(context, ALPHA_ONE);
            submitChatMessage(context, ALPHA_TWO);
            submitChatMessage(context, VERSION_HISTORY);
            submitChatMessage(context, BETA_THREE);

            assertEquals(SEEDED_MESSAGES.size(), onClient(context, c -> MixinRelay.historyManager.size()), "seeded history size");
            assertEquals(SEEDED_MESSAGES, readLines(historyFile), "history file after seeded chat");
            assertEquals(ALPHA_TWO, onClient(context, c -> MixinRelay.historyManager.search("commandr gametest alpha").next()), "newest seeded matching entry");

            testSearchCycleApplyAndSubmit(context);
            testCloseAndReopenResetsState(context);
            testCommandSuggestionSuppression(context);

            List<String> expectedLines = List.of(ALPHA_ONE, ALPHA_TWO, VERSION_HISTORY, BETA_THREE, ALPHA_TWO);
            assertEquals(expectedLines, readLines(historyFile), "history file after submitted suggestion");
            assertTrue(!Files.exists(historyFile.resolveSibling(historyFile.getFileName() + ".tmp")), "no temp history file should remain");

            HistoryManager reloaded = reloadHistory();
            assertEquals(expectedLines.size(), reloaded.size(), "reloaded history size");
            assertEquals(ALPHA_TWO, reloaded.search("commandr gametest alpha").next(), "reloaded newest matching entry");
            assertEquals(VERSION_HISTORY, reloaded.search("from history").next(), "reloaded persisted slash entry");
            assertEquals(expectedLines, readLines(historyFile), "history file after reload");
            log("All Command R client gametest assertions passed");
        }
    }

    private static void testSearchCycleApplyAndSubmit(ClientGameTestContext context) {
        log("Scenario: search, cycle, no-match, apply suggestion, submit");
        TestInput input = context.getInput();
        input.pressKey(options -> options.keyChat);
        context.waitForScreen(ChatScreen.class);
        assertTrue(onClient(context, c -> MixinRelay.chatScreenState.getIsOpen()), "chat screen should be marked open");

        String query = "commandr gametest alpha";
        input.typeChars(query);
        context.waitTicks(2);
        assertEquals(query, chatInputValue(context), "typed query should be in chat input");
        assertEquals(query, onClient(context, c -> MixinRelay.chatScreenState.getSearchQuery()), "typed query should be recorded by ChatScreenMixin.onEdited");
        assertTrue(!onClient(context, c -> MixinRelay.chatScreenState.getIsSearching()), "typing alone must not enter search mode");
        assertTrue(!suggestionsVisible(context), "suggestions must be hidden before Ctrl+R");

        pressSearchChord(context, false);
        assertSearching(context, true);
        assertEquals(List.of(ALPHA_TWO), currentSuggestions(context), "first Ctrl+R should suggest newest match");
        assertChatInputX(context, true);

        pressSearchChord(context, false);
        assertEquals(List.of(ALPHA_ONE), currentSuggestions(context), "second Ctrl+R should suggest older match");

        pressSearchChord(context, true);
        assertEquals(List.of(ALPHA_TWO), currentSuggestions(context), "Shift+Ctrl+R should go back to previous match");

        pressSearchChord(context, false);
        assertEquals(List.of(ALPHA_ONE), currentSuggestions(context), "Ctrl+R after going back should advance again");

        input.typeChars(" xyz");
        context.waitTicks(2);
        assertEquals("commandr gametest alpha xyz", onClient(context, c -> MixinRelay.chatScreenState.getSearchQuery()), "search query should update when typing in search mode");
        assertTrue(onClient(context, c -> MixinRelay.chatScreenController.getIsSearchEmpty()), "no matching history should mark search empty");
        assertTrue(onClient(context, c -> MixinRelay.chatScreenState.getIsSearching()), "search mode should remain active with no matches");

        for (int i = 0; i < 4; i++) {
            input.pressKey(InputConstants.KEY_BACKSPACE);
        }
        context.waitTicks(2);
        assertEquals(query, onClient(context, c -> MixinRelay.chatScreenState.getSearchQuery()), "backspace should restore original query");
        assertTrue(!onClient(context, c -> MixinRelay.chatScreenController.getIsSearchEmpty()), "search empty flag should clear after restoring match");
        assertEquals(List.of(ALPHA_TWO), currentSuggestions(context), "restored query should show newest matching suggestion again");

        input.pressKey(InputConstants.KEY_TAB);
        context.waitTicks(2);
        assertEquals(ALPHA_TWO, chatInputValue(context), "Tab should apply current suggestion to chat input");
        assertTrue(!onClient(context, c -> MixinRelay.chatScreenState.getIsSearching()), "applying suggestion should leave search mode");
        assertTrue(!suggestionsVisible(context), "applying suggestion should hide suggestions");
        assertTrue(onClient(context, c -> c.gui.screen() instanceof ChatScreen), "applying suggestion must keep chat open");
        assertChatInputX(context, false);

        int beforeSubmit = onClient(context, c -> MixinRelay.historyManager.size());
        input.pressKey(InputConstants.KEY_RETURN);
        context.waitForScreen(null);
        context.waitTicks(2);
        assertEquals(beforeSubmit + 1, onClient(context, c -> MixinRelay.historyManager.size()), "Enter should append submitted suggestion to history");
        assertTrue(!onClient(context, c -> MixinRelay.chatScreenState.getIsOpen()), "closing chat screen should mark it closed");
        assertEquals(ALPHA_TWO, onClient(context, c -> MixinRelay.historyManager.search("commandr gametest alpha").next()), "submitted suggestion should be newest matching history");
    }

    private static void testCloseAndReopenResetsState(ClientGameTestContext context) {
        log("Scenario: close in search mode and reopen resets state");
        TestInput input = context.getInput();
        input.pressKey(options -> options.keyChat);
        context.waitForScreen(ChatScreen.class);
        input.typeChars("commandr gametest beta");
        context.waitTicks(2);
        pressSearchChord(context, false);
        assertEquals(List.of(BETA_THREE), currentSuggestions(context), "beta query should match seeded beta message");
        assertSearching(context, true);

        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        assertTrue(onClient(context, c -> c.gui.screen() instanceof ChatScreen), "first Esc should dismiss suggestion popup, not close chat");
        assertTrue(!suggestionsVisible(context), "first Esc should dismiss suggestion popup");
        assertTrue(onClient(context, c -> MixinRelay.chatScreenState.getIsSearching()), "dismissing popup should keep search mode state");

        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(null);
        context.waitTicks(2);
        assertTrue(!onClient(context, c -> MixinRelay.chatScreenState.getIsOpen()), "Esc should mark chat screen closed");
        assertTrue(!onClient(context, c -> MixinRelay.chatScreenState.getIsSearching()), "Esc should clear search mode");
        assertEquals("", onClient(context, c -> MixinRelay.chatScreenState.getSearchQuery()), "Esc should clear search query");

        input.pressKey(options -> options.keyChat);
        context.waitForScreen(ChatScreen.class);
        context.waitTicks(2);
        assertTrue(onClient(context, c -> MixinRelay.chatScreenState.getIsOpen()), "reopened chat should be marked open");
        assertTrue(!onClient(context, c -> MixinRelay.chatScreenState.getIsSearching()), "reopened chat must not be searching");
        assertEquals("", onClient(context, c -> MixinRelay.chatScreenState.getSearchQuery()), "reopened chat search query must be empty");
        assertEquals("", chatInputValue(context), "reopened chat input must be empty");
        assertTrue(!suggestionsVisible(context), "reopened chat must not show suggestions");
        assertChatInputX(context, false);

        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(null);
        context.waitTicks(2);
    }

    private static void testCommandSuggestionSuppression(ClientGameTestContext context) {
        log("Scenario: command suggestion suppression in search mode");
        TestInput input = context.getInput();
        input.pressKey(options -> options.keyChat);
        context.waitForScreen(ChatScreen.class);
        input.typeChars("/ver");
        context.waitFor(client -> hasSuggestion(client, "version"), 100);
        assertTrue(suggestionsVisible(context), "vanilla /ver must show a command suggestion before enabling search");
        List<String> baseline = currentSuggestions(context);
        assertTrue(baseline.contains("version"), "vanilla /ver baseline should include the version suggestion, got " + baseline);
        log("Suggestions for /ver before search: " + baseline);

        pressSearchChord(context, false);
        assertSearching(context, true);
        assertEquals(List.of(VERSION_HISTORY), currentSuggestions(context), "searching /ver should show commandr history suggestion, not vanilla /version completion");
        assertChatInputX(context, true);

        input.typeChars("sion");
        context.waitTicks(3);
        assertEquals("/version", chatInputValue(context), "typed query should be /version");
        assertEquals("/version", onClient(context, c -> MixinRelay.chatScreenState.getSearchQuery()), "query should be updated while searching");
        assertSearching(context, true);
        assertTrue(suggestionsVisible(context), "vanilla command updates must not hide commandr suggestions while searching");
        assertEquals(List.of(VERSION_HISTORY), currentSuggestions(context), "commandr suggestion should survive typing /version in search mode");

        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitTicks(2);
        input.pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(null);
        context.waitTicks(2);
    }

    private static void submitChatMessage(ClientGameTestContext context, String message) {
        TestInput input = context.getInput();
        input.pressKey(options -> options.keyChat);
        context.waitForScreen(ChatScreen.class);
        context.waitTicks(1);
        assertTrue(onClient(context, c -> MixinRelay.chatScreenState.getIsOpen()), "opening chat should set open state");
        input.typeChars(message);
        context.waitTick();
        assertEquals(message, chatInputValue(context), "message should be typed into chat input");
        input.pressKey(InputConstants.KEY_RETURN);
        context.waitForScreen(null);
        context.waitTicks(2);
        assertTrue(!onClient(context, c -> MixinRelay.chatScreenState.getIsOpen()), "submitting chat should mark chat closed");
    }

    private static void pressSearchChord(ClientGameTestContext context, boolean withShift) {
        TestInput input = context.getInput();
        if (withShift) {
            input.holdKey(InputConstants.KEY_LSHIFT);
        }
        input.holdKey(InputConstants.KEY_LCONTROL);
        try {
            input.pressKey(InputConstants.KEY_R);
        } finally {
            input.releaseKey(InputConstants.KEY_LCONTROL);
            if (withShift) {
                input.releaseKey(InputConstants.KEY_LSHIFT);
            }
        }
        context.waitTicks(2);
    }

    private static void assertSearching(ClientGameTestContext context, boolean expected) {
        boolean searching = onClient(context, c -> MixinRelay.chatScreenState.getIsSearching());
        boolean visible = suggestionsVisible(context);
        assertEquals(expected, searching, "search mode state");
        assertEquals(expected, visible, "suggestion popup visibility in search mode");
        if (expected) {
            assertTrue(!currentSuggestions(context).isEmpty(), "search mode with match should expose suggestion text");
        }
    }

    private static boolean hasSuggestion(Minecraft client, String text) {
        if (!(client.gui.screen() instanceof ChatScreen screen)) {
            return false;
        }
        CommandSuggestions suggestions = ((ChatScreenAccessor) screen).getCommandSuggestions();
        if (!suggestions.isVisible()) {
            return false;
        }
        CommandSuggestions.SuggestionsList list = ((CommandSuggestionsTestAccessor) suggestions).getSuggestions();
        if (list == null) {
            return false;
        }
        return ((SuggestionsListTestAccessor) list).getSuggestionList().stream().anyMatch(suggestion -> suggestion.getText().equals(text));
    }

    private static boolean suggestionsVisible(ClientGameTestContext context) {
        return onClient(context, c -> ((ChatScreenAccessor) currentChatScreen(c)).getCommandSuggestions().isVisible());
    }

    private static List<String> currentSuggestions(ClientGameTestContext context) {
        return onClient(context, c -> {
            ChatScreen screen = currentChatScreen(c);
            CommandSuggestions suggestions = ((ChatScreenAccessor) screen).getCommandSuggestions();
            if (!suggestions.isVisible()) {
                return List.of();
            }
            CommandSuggestions.SuggestionsList list = ((CommandSuggestionsTestAccessor) suggestions).getSuggestions();
            if (list == null) {
                return List.of();
            }
            return ((SuggestionsListTestAccessor) list).getSuggestionList().stream().map(Suggestion::getText).toList();
        });
    }

    private static String chatInputValue(ClientGameTestContext context) {
        return onClient(context, c -> ((ChatScreenAccessor) currentChatScreen(c)).getInput().getValue());
    }

    private static void assertChatInputX(ClientGameTestContext context, boolean searching) {
        int x = onClient(context, c -> ((ChatScreenAccessor) currentChatScreen(c)).getInput().getX());
        if (searching) {
            assertTrue(x > 4, "chat EditBox should be offset right while rendering the search prefix, but x was " + x);
        } else {
            assertEquals(4, x, "chat EditBox x offset should reset to default after leaving search mode");
        }
    }

    private static ChatScreen currentChatScreen(Minecraft client) {
        if (client.gui.screen() instanceof ChatScreen screen) {
            return screen;
        }
        throw new AssertionError("expected ChatScreen but got " + client.gui.screen());
    }

    private static <T> T onClient(ClientGameTestContext context, Function<Minecraft, T> function) {
        try {
            return context.computeOnClient(function::apply);
        } catch (AssertionError e) {
            throw e;
        } catch (Throwable t) {
            throw new AssertionError("client-thread action failed", t);
        }
    }

    private static HistoryManager reloadHistory() {
        try {
            return new FileHistoryManager();
        } catch (IOException e) {
            throw new AssertionError("failed to reload history file", e);
        }
    }

    private static List<String> readLines(Path path) {
        try {
            return Files.readAllLines(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError("failed to read " + path, e);
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError(message + " - expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static void log(String message) {
        System.out.println("[CommandR gametest] " + message);
    }
}
