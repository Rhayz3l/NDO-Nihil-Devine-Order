package dev.nihil.divineorder.platform;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import static org.junit.jupiter.api.Assertions.*;

class FishingHookProbeTest {
    private static ClassNode hook(String owner, String call) {
        var type = new ClassNode(); type.name = "game/FishingHook";
        var method = new MethodNode(Opcodes.ACC_PUBLIC, "retrieve", "()V", null, null);
        method.instructions.add(new InsnNode(Opcodes.NOP));
        if (call != null) method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, owner, call, "(F)F"));
        type.methods.add(method);
        // The handler is merged into the class even when nothing calls it.
        type.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "modify$zza000$nihil$luck", "(F)F", null, null));
        return type;
    }
    @Test void onlyARealCallCountsAsInjected() {
        assertTrue(FishingHookProbe.calls(hook("game/FishingHook", "modify$zza000$nihil$luck")));
        assertFalse(FishingHookProbe.calls(hook("game/FishingHook", null)));
        assertFalse(FishingHookProbe.calls(hook("game/FishingHook", "modify$zza000$other$luck")));
        assertFalse(FishingHookProbe.calls(hook("game/Other", "modify$zza000$nihil$luck")));
    }
}
