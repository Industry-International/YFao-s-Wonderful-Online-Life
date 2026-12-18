package org.yfao.mixin;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.yfao.client.CocoonChat;

/** 只略过折叠消息的行布局，保留原版签名、历史、举报和撤回处理。 */
@Mixin(ChatComponent.class)
abstract class CocoonChatMixin {
    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"), cancellable = true)
    private void wol$foldDisplayLine(GuiMessage message, CallbackInfo ci) {
        if (CocoonChat.folded(message)) {
            ci.cancel();
        }
    }
}
