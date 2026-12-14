package com.github.veivel.commandr.client;

import static com.github.veivel.commandr.Commandr.id;

import com.github.veivel.commandr.core.MixinRelay;
import com.mojang.blaze3d.platform.InputConstants;
import net.blay09.mods.kuma.api.InputBinding;
import net.blay09.mods.kuma.api.KeyModifier;
import net.blay09.mods.kuma.api.KeyModifiers;
import net.blay09.mods.kuma.api.Kuma;
import net.blay09.mods.kuma.api.ManagedKeyMapping;

public class ModKeyMappings {

    public static ManagedKeyMapping search;
    public static ManagedKeyMapping previous;

    public static void initialize() {
        previous = Kuma.createKeyMapping(id("previous"))
            .withDefault(
                InputBinding.key(
                    InputConstants.KEY_R,
                    KeyModifiers.of(KeyModifier.CONTROL, KeyModifier.SHIFT)
                )
            )
            .handleScreenInput(event -> {
                MixinRelay.chatScreenController.handlePrevKey();
                return true;
            })
            .withScreenInputPredicate(event -> true)
            .enableKeyRepeat()
            .build();

        search = Kuma.createKeyMapping(id("search"))
            .withDefault(
                InputBinding.key(
                    InputConstants.KEY_R,
                    KeyModifiers.of(KeyModifier.CONTROL)
                )
            )
            .handleScreenInput(event -> {
                MixinRelay.chatScreenController.handleActionKey();
                return true;
            })
            .withScreenInputPredicate(event -> true)
            .enableKeyRepeat()
            .build();
    }
}
