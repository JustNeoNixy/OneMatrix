package io.github.justneonixy.matrixchat.mixin;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Marker for design-ui's TabRow (the tab row PolyPlus uses). The actual patch is done in
 * MatrixMixinPlugin.preApply, because Mixin can't select a method named like "TabRow-qdBH1NA".
 */
@Mixin(targets = "org.polyfrost.design.ui.components.TabsKt")
public class PolyPlusTabRowMixin {
}
