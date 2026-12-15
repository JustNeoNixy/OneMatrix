package io.github.justneonixy.matrixchat.mixin;

import androidx.compose.runtime.Composer;
import androidx.compose.ui.Modifier;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.justneonixy.matrixchat.MatrixSocialUi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The centre pane of the main menu's Messages panel (friends list), shown instead of a Matrix chat. */
@Mixin(targets = "org.polyfrost.polyplus.client.gui.lobbysocial.SocialDirectoryKt")
public class PolyPlusLobbyCenterMixin {
    @Inject(method = "RosterPane", at = @At("HEAD"), cancellable = true, remap = false)
    private static void matrixchat$roster(
        CallbackInfo ci,
        @Local(argsOnly = true) Modifier modifier,
        @Local(argsOnly = true) Composer composer
    ) {
        if (MatrixSocialUi.isMatrixLobbyActive()) {
            MatrixSocialUi.MatrixSocialDetail(modifier, composer, 0);
            ci.cancel();
        }
    }
}
