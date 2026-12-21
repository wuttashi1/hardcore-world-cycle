package dev.hwc;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Static bytecode check only: no Minecraft classes are initialized and no server is launched. */
class MixinTargetsTest {
    private ClassNode read(String name) throws IOException {
        try (var input = getClass().getClassLoader().getResourceAsStream(name + ".class")) {
            assertNotNull(input, name); var node = new ClassNode(); new ClassReader(input).accept(node, 0); return node;
        }
    }
    private Object value(AnnotationNode node, String key) {
        if (node.values == null) return null;
        for (int i=0; i<node.values.size(); i+=2) if (node.values.get(i).equals(key)) return node.values.get(i+1);
        return null;
    }
    @Test void requiredTargetsExistInPinned262Bytecode() throws Exception {
        String[] mixins = {"ServerAccess", "RunLevelMixin", "PlayerDeathMixin", "InputMixin", "PortalMixin", "PortalIgnitionMixin", "EndPortalMixin", "PlayerDataMixin", "JoinGateMixin", "StatsAccess", "StorageFailureMixin", "SnapshotSaveMixin", "TotemInvitationMixin"};
        for (String name : mixins) {
            var mixin = read("dev/hwc/platform/mc262/mixin/" + name);
            var annotation = mixin.invisibleAnnotations.stream().filter(a -> a.desc.endsWith("/Mixin;")).findFirst().orElseThrow();
            Type targetType = (Type)((List<?>)value(annotation, "value")).getFirst();
            var target = read(targetType.getInternalName());
            for (var method : mixin.methods) {
                var annotations = new ArrayList<AnnotationNode>();
                if (method.visibleAnnotations != null) annotations.addAll(method.visibleAnnotations);
                if (method.invisibleAnnotations != null) annotations.addAll(method.invisibleAnnotations);
                for (var a : annotations) {
                    if (a.desc.endsWith("/Accessor;")) {
                        String field = (String)value(a, "value");
                        assertTrue(target.fields.stream().anyMatch(f -> f.name.equals(field)), name + " -> " + field);
                        assertEquals(Type.getReturnType(method.desc).getDescriptor(), target.fields.stream().filter(f -> f.name.equals(field)).findFirst().orElseThrow().desc);
                    }
                    if (a.desc.endsWith("/Redirect;")) {
                        Object atValue = value(a, "at");
                        var at = (AnnotationNode)(atValue instanceof List<?> list ? list.getFirst() : atValue);
                        String call = (String)value(at, "target");
                        int semicolon = call.indexOf(';');
                        String owner = call.substring(1, semicolon), signature = call.substring(semicolon + 1);
                        String methodName = signature.substring(0, signature.indexOf('(')), descriptor = signature.substring(signature.indexOf('('));
                        for (Object selector : (List<?>)value(a, "method")) {
                            long matches = target.methods.stream().filter(m -> m.name.equals(selector)).flatMap(m -> Arrays.stream(m.instructions.toArray()))
                                    .filter(i -> i instanceof MethodInsnNode invoke && invoke.owner.equals(owner) && invoke.name.equals(methodName) && invoke.desc.equals(descriptor)).count();
                            assertEquals(1, matches, name + " redirect must match exactly one invocation");
                        }
                    }
                    if (a.desc.endsWith("/Inject;") || a.desc.endsWith("/Redirect;")) {
                        for (Object selector : (List<?>)value(a, "method")) {
                            String called = selector.toString();
                            assertTrue(target.methods.stream().anyMatch(m -> m.name.equals(called)), name + " -> " + called);
                        }
                    }
                }
            }
        }
    }
}
