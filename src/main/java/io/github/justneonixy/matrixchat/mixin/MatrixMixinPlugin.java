package io.github.justneonixy.matrixchat.mixin;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** The PolyPlus mixins only make sense when PolyPlus is installed. */
public class MatrixMixinPlugin implements IMixinConfigPlugin {
    private boolean polyPlus;

    @Override
    public void onLoad(String mixinPackage) {
        polyPlus = FabricLoader.getInstance().isModLoaded("polyplus");
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return polyPlus;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (!mixinClassName.endsWith("PolyPlusTabRowMixin")) return;
        patchTabRow(targetClass);
    }

    private static final String UI = "io/github/justneonixy/matrixchat/MatrixSocialUi";
    private static final String COMP = "org/polyfrost/design/ui/components/";
    private static final String HEAD = "(Ljava/util/List;Ljava/lang/Object;Lkotlin/jvm/functions/Function1;"
        + "Landroidx/compose/ui/Modifier;L" + COMP + "TabStyle;L" + COMP + "ControlSize;";

    /**
     * design-ui's TabRow has a hyphenated, mangled JVM name (TabRow-xxxx), which Mixin's selectors
     * can't parse, so the hooks are written straight into the method's bytecode: each of the first
     * six parameters is passed through a function of ours before the body runs.
     */
    private static void patchTabRow(ClassNode cls) {
        for (MethodNode m : cls.methods) {
            if (!m.name.startsWith("TabRow-") || m.name.contains("$") || !m.desc.startsWith(HEAD)) continue;
            InsnList il = new InsnList();
            hook(il, 0, "tabsFor", "(Ljava/util/List;)Ljava/util/List;");
            hook(il, 1, "selectedFor", "(Ljava/lang/Object;)Ljava/lang/Object;");
            hook(il, 2, "onSelectFor", "(Lkotlin/jvm/functions/Function1;)Lkotlin/jvm/functions/Function1;");
            hook(il, 4, "noteStyle", "(L" + COMP + "TabStyle;)L" + COMP + "TabStyle;");
            hook(il, 5, "noteSize", "(L" + COMP + "ControlSize;)L" + COMP + "ControlSize;");
            m.instructions.insert(il);
        }
    }

    private static void hook(InsnList il, int slot, String name, String desc) {
        il.add(new VarInsnNode(Opcodes.ALOAD, slot));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, UI, name, desc, false));
        il.add(new VarInsnNode(Opcodes.ASTORE, slot));
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
