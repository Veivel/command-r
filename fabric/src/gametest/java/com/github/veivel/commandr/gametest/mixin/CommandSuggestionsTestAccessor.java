package com.github.veivel.commandr.gametest.mixin;

import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CommandSuggestions.class)
public interface CommandSuggestionsTestAccessor {
    @Accessor("suggestions")
    CommandSuggestions.SuggestionsList getSuggestions();
}
