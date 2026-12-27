package com.github.veivel.commandr.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

class MixinAuditTest {

    private static final List<String> PROJECT_MIXINS = List.of(
        "com.github.veivel.commandr.mixin.ChatComponentMixin",
        "com.github.veivel.commandr.mixin.ChatScreenAccessor",
        "com.github.veivel.commandr.mixin.ChatScreenMixin",
        "com.github.veivel.commandr.mixin.CommandSuggestionsAccessor",
        "com.github.veivel.commandr.mixin.CommandSuggestionsMixin",
        "com.github.veivel.commandr.mixin.EditBoxMixin",
        "com.github.veivel.commandr.mixin.SuggestionsListMixin"
    );

    @Test
    void allMixinsApply() {
        MixinEnvironment environment = MixinEnvironment.getCurrentEnvironment();
        assertEquals(
            MixinEnvironment.Side.CLIENT,
            environment.getSide(),
            "mixin audit must run in the client environment"
        );
        assertNotNull(environment.getActiveTransformer(), "mixin transformer is not active");

        environment.audit();

        // Mixin 0.8.7 records application on the mixin's own ClassInfo, so lookup by
        // project mixin class name proves the config was registered and each mixin applied.
        for (String mixinClass : PROJECT_MIXINS) {
            boolean applied = Mixins.getMixinsForClass(mixinClass).stream()
                .map(IMixinInfo::getClassName)
                .anyMatch(mixinClass::equals);
            assertTrue(applied, () -> mixinClass + " was not applied during mixin audit");
        }
    }
}
