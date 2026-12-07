package com.rieno.gadgetsandgizmos.lib.compat.letitwalk;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;

// Check hardware gating, hosted member access and the supplied native mod's binary contracts
public final class LetItWalkChecks{
    private static int assertions;

    public static void main(String[] args) throws Exception{
        contextChecks();
        memberChecks();
        for(String arg : args) nativeChecks(Path.of(arg));
        System.out.println("Let It Walk checks passed: " + assertions + " assertions");
    }

    private static void contextChecks(){
        var ground = context(true, false, false, 0, 0, 0, 0, 0, 0, 0, 0);
        for(String action : List.of("movement", "parking", "jump", "height", "lean", "stop", "status", "limb")){
            check(ground.supports(action), "Assembled walker exposes " + action);
            check(!context(false, true, true, 2, 2, 2, 2, 2, 2, 2, 2).supports(action), "Disassembled walker hides " + action);
        }
        for(String action : List.of("flight", "climbing", "dash", "grab", "jet_mount", "joint", "control_board", "control_desk", "plunger", "connector", "connector_facing", "allay", "signal_lever"))
            check(!ground.supports(action), "Missing hardware hides " + action);
        var equipped = context(true, true, true, 1, 1, 1, 1, 1, 1, 1, 1);
        for(String action : List.of("flight", "climbing", "dash", "grab", "jet_mount", "joint", "control_board", "control_desk", "plunger", "connector", "connector_facing", "allay", "signal_lever")){
            check(equipped.supports(action), "Present hardware exposes " + action);
            check(!context(false, true, true, 1, 1, 1, 1, 1, 1, 1, 1).supports(action), "Assembly gates " + action);
        }
        var dash = context(true, false, false, 1, 0, 0, 0, 0, 0, 0, 0);
        check(dash.supports("dash") && !dash.supports("flight") && !dash.supports("grab"), "Dash mounts do not grant hover or grip");
        var spike = context(true, false, false, 0, 1, 0, 0, 0, 0, 0, 0);
        check(spike.supports("grab") && !spike.supports("dash"), "Spike mounts grant native grip only");
        var stopping = new LetItWalkApi.Context(true, true, false, true, 256, 1, 2, 0, false, false, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        check(stopping.supports("flight"), "Flight can still be stopped after jet loss");
        check(!equipped.supports("unknown"), "Unknown controls stay unavailable");
    }

    private static LetItWalkApi.Context context(boolean assembled, boolean climb, boolean fly, int jets, int spikes,
                                               int joints, int boards, int desks, int plungers, int connectors, int allays){
        return new LetItWalkApi.Context(assembled, true, false, false, 128, 1, 4, 0, climb, fly,
                jets, spikes, joints, boards, desks, plungers, connectors, allays, boards);
    }

    private static void memberChecks(){
        var host = new PrivateHost();
        check(WalkerAccess.call(host, "walker") == host.brain, "Private carried host exposes its public walker contract");
        check(WalkerAccess.number(host, "rpm", 0) == 128, "Read a native public numeric field");
        WalkerAccess.set(host, "rpm", 64D);
        check(WalkerAccess.number(host, "rpm", 0) == 64, "Write a native public numeric field");
        check(Float.valueOf(64F).equals(WalkerAccess.call(host, "driveSpeed")), "Dispatch the private carried override through its public superclass contract");
        WalkerAccess.call(host, "receiveInput", 257, 42L);
        check(host.keys == 257 && host.tick == 42, "Dispatch input without narrowing the native timestamp");
        check(WalkerAccess.call(host, "missing") == null, "Missing optional methods are unavailable");
        host.rpm = Double.NaN;
        check(WalkerAccess.number(host, "rpm", 1) == 1, "Non-finite readings fall back safely");
        check(WalkerAccess.get(host, "missing") == null, "Legacy missing optional fields are neutral");
        check(LetItWalkApi.find(null) == null, "Absent hosts stay unavailable");
    }

    private static void nativeChecks(Path path) throws Exception{
        Map<String, ClassNode> classes = new LinkedHashMap<>();
        try(var jar = new JarFile(path.toFile())){
            for(var entry : jar.stream().filter(val -> val.getName().startsWith("dev/letitwalk/") && val.getName().endsWith(".class")).toList()){
                var node = new ClassNode();
                try(var input = jar.getInputStream(entry)){ new ClassReader(input).accept(node, ClassReader.SKIP_CODE); }
                classes.put(node.name.substring("dev/letitwalk/".length()), node);
            }
        }
        method(classes, "content/WalkerCoreBlockEntity", "isAssembled", "()Z");
        method(classes, "content/WalkerCoreBlockEntity", "isPowered", "()Z");
        method(classes, "content/WalkerCoreBlockEntity", "walking", "()Ljava/util/List;");
        method(classes, "content/WalkerCoreBlockEntity", "receiveInput", "(IJ)V");
        method(classes, "content/WalkerCoreBlockEntity", "receiveTurn", "(D)V");
        method(classes, "content/WalkerCoreBlockEntity", "receiveLean", "(DD)V");
        method(classes, "content/WalkerCoreBlockEntity", "linked", "(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;)Ldev/letitwalk/content/WalkerCoreBlockEntity;");
        for(String name : List.of("legs", "parked", "flying", "jetsStopping", "jetPower", "input", "lastInputTime", "throttle", "strafe", "gear", "terrainNormal", "targetVelocity", "heightError", "groundFallRate"))
            field(classes, "content/WalkerCoreBlockEntity", name);
        method(classes, "walker/WalkerFlight", "tick", "(Ldev/letitwalk/content/WalkerCoreBlockEntity;Ldev/ryanhcode/sable/sublevel/ServerSubLevel;Ljava/util/List;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Vector3d;IJ)V");
        method(classes, "walker/WalkerFlight", "toggle", "(Ldev/letitwalk/content/WalkerCoreBlockEntity;Ldev/ryanhcode/sable/sublevel/ServerSubLevel;Ljava/util/List;Z)Z");
        method(classes, "walker/WalkerFlight", "canFly", "(Ljava/util/List;)Z");
        method(classes, "walker/WalkerClimb", "canClimb", "(Ljava/util/List;)Z");
        method(classes, "walker/WalkerBrain", "maxGear", "(F)I");
        for(var key : Map.of("KEY_FORWARD", 1, "KEY_BACK", 2, "KEY_CRAB", 262144, "KEY_DASH", 65536,
                "KEY_GRAB", 131072, "GEAR_SHIFT", 8, "GEAR_MASK", 7, "KEY_JUMP", 64, "KEY_UP", 16, "KEY_DOWN", 32).entrySet()){
            var field = classes.get("walker/WalkerBrain").fields.stream().filter(val -> val.name.equals(key.getKey())).findFirst().orElseThrow();
            check(key.getValue().equals(field.value), "Native key contract: " + key.getKey());
        }
        if(classes.containsKey("content/WalkerHost")){
            check(classes.get("content/WalkerCoreBlockEntity").superName.equals("net/minecraft/world/level/block/entity/BlockEntity"), "The new brain is distinct from its kinetic host");
            check(classes.get("content/KineticWalkerCoreBlockEntity").interfaces.contains("dev/letitwalk/content/WalkerHost"), "Kinetic core implements WalkerHost");
            method(classes, "content/KineticWalkerCoreBlockEntity", "walker", "()Ldev/letitwalk/content/WalkerCoreBlockEntity;");
            method(classes, "content/WalkerCoreBlockEntity", "driveSpeed", "()F");
            method(classes, "content/WalkerCoreBlockEntity", "facing", "()Lnet/minecraft/core/Direction;");
            method(classes, "content/WalkerCoreBlockEntity", "receiveLimb", "(III)V");
            method(classes, "content/ConnectorBlockEntity", "steered", "()Ldev/letitwalk/content/WalkerCoreBlockEntity;");
            method(classes, "content/AllayVesselBlockEntity", "steer", "(IDDJ)V");
            check(classes.get("content/AllayVesselBlockEntity").methods.stream().anyMatch(val -> val.name.equals("wander") && val.desc.equals("()V")), "Allay ownership injection target exists");
            method(classes, "content/ControlBoardBlockEntity", "controls", "()[I");
            method(classes, "content/ControlDeskBlockEntity", "portValue", "(I)I");
            method(classes, "content/RedstonePlungerBlockEntity", "input", "()I");
            method(classes, "content/JetMountBlockEntity", "aim", "(II)V");
            method(classes, "content/JetMountBlockEntity", "hasEngine", "()Z");
            method(classes, "content/JetMountBlockEntity", "hasSpike", "()Z");
            method(classes, "content/LegJointBlockEntity", "setJointMode", "(Ldev/letitwalk/content/JointMode;)V");
            method(classes, "content/LegJointBlockEntity", "setLimbMode", "(Ldev/letitwalk/content/LimbMode;)V");
            method(classes, "content/LegJointBlockEntity", "setRestOffset", "(I)I");
            method(classes, "content/LegJointBlockEntity", "setRestOffset2", "(I)I");
            method(classes, "walker/BuiltLegAssembler", "markEdited", "()V");
            method(classes, "content/ConnectorBlockEntity", "setForward", "(Lnet/minecraft/core/Direction;)V");
            method(classes, "content/SignalLeverBlock", "setPower", "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/player/Player;)V");
        }
        System.out.println("Validated native contracts: " + path.getFileName());
    }

    private static void method(Map<String, ClassNode> classes, String type, String name, String descriptor){
        var node = classes.get(type);
        check(node != null && node.methods.stream().anyMatch(val -> val.name.equals(name) && val.desc.equals(descriptor)
                && (val.access & Opcodes.ACC_PUBLIC) != 0), "Native method: " + type + "." + name + descriptor);
    }
    private static void field(Map<String, ClassNode> classes, String type, String name){
        var node = classes.get(type);
        check(node != null && node.fields.stream().anyMatch(val -> val.name.equals(name) && (val.access & Opcodes.ACC_PUBLIC) != 0), "Native field: " + type + "." + name);
    }
    private static void check(boolean condition, String message){
        assertions++;
        if(!condition) throw new AssertionError(message);
    }

    public static class PublicBrain{
        public float driveSpeed(){ return 0; }
    }

    private static final class PrivateHost extends PublicBrain{
        private final Object brain = new Object();
        public double rpm = 128;
        public int keys;
        public long tick;
        public Object walker(){ return brain; }
        public float driveSpeed(){ return (float)rpm; }
        public void receiveInput(int keys, long tick){ this.keys = keys; this.tick = tick; }
    }
}
