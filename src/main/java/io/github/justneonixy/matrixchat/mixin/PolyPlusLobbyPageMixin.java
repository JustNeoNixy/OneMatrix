package io.github.justneonixy.matrixchat.mixin;

import androidx.compose.runtime.Composer;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.justneonixy.matrixchat.MatrixSocialUi;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Messages page on OneClient's main menu. */
@Mixin(targets = "org.polyfrost.polyplus.client.gui.lobbysocial.SocialPageKt")
public class PolyPlusLobbyPageMixin {
    @Inject(method = "SocialPage", at = @At("HEAD"), cancellable = true, remap = false)
    private static void matrixchat$page(
        CallbackInfo ci,
        @Local(argsOnly = true) Function0<Unit> onBack,
        @Local(argsOnly = true) Composer composer
    ) {
        if (MatrixSocialUi.isMatrixLobbyActive()) {
            MatrixSocialUi.MatrixLobbyPage(onBack, composer, 0);
            ci.cancel();
        } else {
            MatrixSocialUi.MatrixLobbyEntry(composer, 0);
        }
    }
}
