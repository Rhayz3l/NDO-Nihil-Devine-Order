package dev.nihil.divineorder.platform;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import java.util.List;
import java.util.Set;

/**
 * With -Dnihil.no-fishing-hook=true, does what another mod could do: the hook class still fishes, but it no longer
 * calls the method that NDO looks for. Names differ in the distributed JAR, so the call is found by its shape.
 */
public final class FishingHookCutter implements IMixinConfigPlugin {
    static boolean enabled() { return Boolean.getBoolean("nihil.no-fishing-hook"); }
    @Override public boolean shouldApplyMixin(String target, String mixin) { return enabled(); }
    @Override public void preApply(String target, ClassNode type, String mixin, IMixinInfo info) {
        int cut = 0;
        for (var method : type.methods) for (var instruction : method.instructions.toArray())
            if (instruction instanceof MethodInsnNode call && call.desc.equals("(F)L" + call.owner + ";")) {
                method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, "dev/nihil/divineorder/platform/ReplacedLuck", "with",
                    "(L" + call.owner + ";F)L" + call.owner + ";"));
                cut++;
            }
        if (cut != 1) throw new IllegalStateException("Expected one luck call in the hook class, found " + cut);
    }
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void postApply(String target, ClassNode type, String mixin, IMixinInfo info) {}
}
