package dev.nihil.divineorder.platform;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import java.util.List;
import java.util.Set;

/**
 * Looks at the finished fishing hook class, after the mixins of every mod, for the call that reads Tyche's luck.
 * It runs while that class is being loaded, so it must not refer to any Minecraft class.
 */
public final class FishingHookProbe implements IMixinConfigPlugin {
    static final String HANDLER = "nihil$luck";
    private static volatile boolean injected;
    static boolean injected() { return injected; }
    /** Mixin adds its own prefix to the name of the handler. */
    static boolean calls(ClassNode type) {
        for (var method : type.methods) for (var instruction : method.instructions)
            if (instruction instanceof MethodInsnNode call && call.owner.equals(type.name) && call.name.endsWith(HANDLER)) return true;
        return false;
    }
    @Override public void postApply(String target, ClassNode type, String mixin, IMixinInfo info) { injected = calls(type); }
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) { return true; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode type, String mixin, IMixinInfo info) {}
}
