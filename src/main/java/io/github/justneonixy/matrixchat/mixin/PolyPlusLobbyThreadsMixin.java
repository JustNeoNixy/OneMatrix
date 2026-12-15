package io.github.justneonixy.matrixchat.mixin;

import androidx.compose.runtime.Composer;
import io.github.justneonixy.matrixchat.MatrixSocialUi;
import androidx.compose.ui.Modifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The conversation list of the main menu's Messages panel. */
@Mixin(targets = "org.polyfrost.polyplus.client.gui.lobbysocial.SocialRowsKt")
public class PolyPlusLobbyThreadsMixin {
    @Inject(method = "ThreadList", at = @At("HEAD"), cancellable = true, remap = false)
    private static void matrixchat$threads(
        @Coerce Object state,
        @Coerce Object list,
        @Coerce Object snapshot,
        Modifier modifier,
        Composer composer,
        int changed,
        CallbackInfo ci
    ) {
        boolean replace = MatrixSocialUi.lobbyListHook(list);
        // The chip goes first in both cases, so it stays visible while Matrix is open.
        MatrixSocialUi.MatrixLobbyChip(composer, 0);
        if (replace) {
            MatrixSocialUi.MatrixLobbyList(modifier, composer, 0);
            ci.cancel();
        }
    }
}
