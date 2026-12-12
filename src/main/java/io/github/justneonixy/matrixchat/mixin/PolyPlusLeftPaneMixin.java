package io.github.justneonixy.matrixchat.mixin;

import androidx.compose.runtime.Composer;
import androidx.compose.ui.Modifier;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.justneonixy.matrixchat.MatrixSocialUi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** PolyPlus' left pane of the Social window (chat list, friends, ...). */
@Mixin(targets = "org.polyfrost.polyplus.client.gui.gamesocial.LeftPaneKt")
public class PolyPlusLeftPaneMixin {
    @Inject(method = "LeftPane", at = @At("HEAD"), cancellable = true, remap = false)
    private static void matrixchat$left(
        CallbackInfo ci,
        @Local(argsOnly = true) Modifier modifier,
        @Local(argsOnly = true) Composer composer
    ) {
        if (MatrixSocialUi.isMatrixSocialActive()) {
            MatrixSocialUi.MatrixSocialLeft(modifier, composer, 0);
            ci.cancel();
        } else {
            MatrixSocialUi.MatrixSocialEntry(composer, 0);
        }
    }
}
