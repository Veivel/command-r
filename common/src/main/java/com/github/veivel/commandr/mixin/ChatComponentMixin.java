package com.github.veivel.commandr.mixin;

import com.github.veivel.commandr.core.MixinRelay;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.CommandHistory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public class ChatComponentMixin extends Object {

    @Inject(at = @At("HEAD"), method = "addRecentChat")
    public void addRecentChat(final String message, CallbackInfo ci) {
        MixinRelay.addToHistory(message);
    }

    // Inject class constructor
    // We choose TAIL as injection point because HEAD is rejected by Sponge mixin (for Forge)
    @Inject(at = @At("TAIL"), method = "<init>")
    private static void ChatComponent(
        final Minecraft minecraft,
        CallbackInfo ci
    ) {
        CommandHistory commandHistory = new CommandHistory(
            minecraft.gameDirectory.toPath()
        );
        List<String> list = new ArrayList<String>(
            commandHistory.history()
        ).reversed();
        MixinRelay.addAllToHistoryIfEmpty(list);
    }
}
