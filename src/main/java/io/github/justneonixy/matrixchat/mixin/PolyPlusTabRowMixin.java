package io.github.justneonixy.matrixchat.mixin;

import io.github.justneonixy.matrixchat.MatrixSocialUi;
import java.util.List;
import kotlin.jvm.functions.Function1;
import org.polyfrost.design.ui.components.ControlSize;
import org.polyfrost.design.ui.components.TabStyle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * design-ui's TabRow, which PolyPlus uses for its Social tabs. We add a "Matrix" tab, but only
 * when the row belongs to PolyPlus (see MatrixSocialUi.tabsFor). The method name carries a
 * mangled suffix (TabRow-xxxx), so it is matched with a regex.
 */
@Mixin(targets = "org.polyfrost.design.ui.components.TabsKt")
public class PolyPlusTabRowMixin {
    @ModifyVariable(method = "/^TabRow-[^$]+$/", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private static List<?> matrixchat$tabs(List<?> tabs) {
        return MatrixSocialUi.tabsFor(tabs);
    }

    @ModifyVariable(method = "/^TabRow-[^$]+$/", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private static Object matrixchat$selected(Object selected) {
        return MatrixSocialUi.selectedFor(selected);
    }

    @ModifyVariable(method = "/^TabRow-[^$]+$/", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private static Function1<Object, kotlin.Unit> matrixchat$onSelect(Function1<Object, kotlin.Unit> onSelect) {
        return MatrixSocialUi.onSelectFor(onSelect);
    }

    @ModifyVariable(method = "/^TabRow-[^$]+$/", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private static TabStyle matrixchat$style(TabStyle style) {
        return MatrixSocialUi.noteStyle(style);
    }

    @ModifyVariable(method = "/^TabRow-[^$]+$/", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private static ControlSize matrixchat$size(ControlSize size) {
        return MatrixSocialUi.noteSize(size);
    }
}
