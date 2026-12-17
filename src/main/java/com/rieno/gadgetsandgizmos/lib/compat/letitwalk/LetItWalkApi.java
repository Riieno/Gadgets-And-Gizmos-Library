package com.rieno.gadgetsandgizmos.lib.compat.letitwalk;

import com.rieno.gadgetsandgizmos.lib.discovery.SubLevelBlockEntityCollector;
import com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyConnection;
import com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyConnectionRegistry;
import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.physics.SablePhysicsBodyApi;
import com.rieno.gadgetsandgizmos.lib.scm.ScmControlProbeRegistry;
import com.rieno.gadgetsandgizmos.lib.scm.ScmPilotControl;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Optional walker capabilities shared by graph hosts, native pilots and assembly consumers
public final class LetItWalkApi{
    private static final Map<BlockEntity, Long> EXTERNAL_INPUT = new java.util.WeakHashMap<>();
    private LetItWalkApi(){}

    // Suspend the vessel's autonomous wandering while a live external pilot owns its input
    public static boolean externallyControlled(BlockEntity core){
        Long tick = EXTERNAL_INPUT.get(core);
        return tick != null && core.getLevel() != null && core.getLevel().getGameTime() >= tick
                && core.getLevel().getGameTime() - tick <= 10;
    }

    // Register reusable adapters under the consuming mod's namespace
    public static void register(ResourceLocation id){
        SableAssemblyConnectionRegistry.register(id, val -> nativeCore(val) != null
                || WalkerAccess.is(val, "content.LegJointBlockEntity"), LetItWalkApi::connections);
        ScmControlProbeRegistry.register(id, 200, (entity, ctx) -> {
            if(!pilotHardware(entity)) return List.of();
            Walker walker = find(entity);
            return walker != null && walker.loaded() ? List.of(new LetItWalkPilotControl(entity, ctx.target())) : List.of();
        });
    }

    // Resolve physical host blocks, carried kinetic brains and native connector routing
    public static @Nullable Walker from(@Nullable BlockEntity entity){
        BlockEntity core = nativeCore(entity);
        if(core == null) return null;
        if(WalkerAccess.is(core, "content.ConnectorBlockEntity")){
            Object target = WalkerAccess.call(core, "steered");
            if(target instanceof BlockEntity brain) core = brain;
        }
        BlockEntity physical = physicalHost(core);
        return physical == null ? null : new Walker(physical, core);
    }

    // Search only this body's loaded native hosts or its own tracked walker assembly
    public static @Nullable Walker find(@Nullable BlockEntity host){
        if(host == null || host.isRemoved() || host.getLevel() == null) return null;
        var body = SableLevelApi.containing(host);
        if(body == null) return null;
        if(WalkerAccess.is(host, "content.PilotControlsBlockEntity")){
            Object id = WalkerAccess.get(host, "linkedWalker");
            if(id instanceof UUID linked){
                if(!(host.getLevel() instanceof ServerLevel level)) return findOnBody(body);
                Object found = WalkerAccess.call(WalkerAccess.type("content.WalkerCoreBlockEntity"), "linked", level.getServer(), linked);
                Walker walker = found instanceof BlockEntity core ? from(core) : null;
                return walker != null && walker.assembled() && walker.member(body.getUniqueId()) ? walker : null;
            }
        }
        Walker direct = from(host);
        if(direct != null && direct.assembled()) return direct;
        Walker local = findOnBody(body);
        if(local != null) return local;
        Object pos = WalkerAccess.call(WalkerAccess.type("walker.WalkerTracker"), "coreOf", body);
        if(!(pos instanceof BlockPos at) || !host.getLevel().isLoaded(at)) return null;
        Walker walker = from(host.getLevel().getBlockEntity(at));
        return walker != null && walker.assembled() && walker.member(body.getUniqueId()) ? walker : null;
    }

    // Keep graph palettes and execution governed by the same live hardware checks
    public static boolean nodeAvailable(@Nullable BlockEntity host, String action){
        Walker walker = find(host);
        return walker != null && walker.context().supports(action);
    }

    private static @Nullable Walker findOnBody(SubLevel body){
        for(BlockEntity entity : SubLevelBlockEntityCollector.getBlockEntities(body, val -> nativeCore(val) != null)){
            Walker walker = from(entity);
            if(walker != null && walker.assembled()) return walker;
        }
        return null;
    }

    private static @Nullable BlockEntity nativeCore(@Nullable BlockEntity entity){
        if(entity == null || entity.isRemoved()) return null;
        if(WalkerAccess.is(entity, "content.WalkerCoreBlockEntity")) return entity;
        Object core = WalkerAccess.callOn(WalkerAccess.type("content.WalkerHost"), entity, "walker");
        return core instanceof BlockEntity brain && WalkerAccess.is(brain, "content.WalkerCoreBlockEntity") ? brain : null;
    }

    private static @Nullable BlockEntity physicalHost(BlockEntity core){
        if(core.getLevel() == null || !core.getLevel().isLoaded(core.getBlockPos())) return null;
        BlockEntity entity = core.getLevel().getBlockEntity(core.getBlockPos());
        return nativeCore(entity) == core ? entity : null;
    }

    private static boolean pilotHardware(@Nullable BlockEntity entity){
        return entity != null && (nativeCore(entity) != null || WalkerAccess.is(entity, "content.PilotControlsBlockEntity")
                || WalkerAccess.is(entity, "content.ControlBoardBlockEntity") || WalkerAccess.is(entity, "content.ControlDeskBlockEntity"));
    }

    private static List<SableAssemblyConnection> connections(ServerSubLevel owner, BlockEntity entity){
        Set<UUID> ids = new LinkedHashSet<>();
        BlockEntity core = nativeCore(entity);
        BlockEntity host = core == null ? null : physicalHost(core);
        Walker walker = host == null ? null : new Walker(host, core);
        if(walker != null){
            ids.addAll(walker.bodyIds());
        }else{
            Object child = WalkerAccess.call(entity, "child");
            if(child instanceof UUID id) ids.add(id);
        }
        ids.remove(owner.getUniqueId());
        return ids.stream().map(SableAssemblyConnection::structural).toList();
    }

    // A detached capability snapshot can be synchronized by any editor without native classes
    public record Context(boolean assembled, boolean powered, boolean parked, boolean flying,
                          double rpm, int gear, int legs, int arms, boolean canClimb, boolean canFly,
                          int jetMounts, int spikeMounts, int joints, int boards, int desks, int plungers,
                          int connectors, int allays, int levers){
        public boolean supports(String action){
            if(!assembled) return false;
            return switch(action){
                case "flight" -> canFly || flying;
                case "climbing" -> canClimb;
                case "dash" -> jetMounts > 0;
                case "grab" -> spikeMounts > 0;
                case "limb" -> arms + legs > 0;
                case "jet_mount" -> jetMounts + spikeMounts > 0;
                case "joint" -> joints > 0;
                case "control_board" -> boards > 0;
                case "control_desk" -> desks > 0;
                case "plunger" -> plungers > 0;
                case "connector", "connector_facing" -> connectors > 0;
                case "signal_lever" -> levers > 0;
                case "allay" -> allays > 0;
                case "movement", "parking", "jump", "height", "lean", "stop", "status" -> true;
                default -> false;
            };
        }
    }

    // Keep the actual native brain private; callers use Minecraft and library value types
    public static final class Walker{
        private final BlockEntity host;
        private final BlockEntity core;
        private List<BlockEntity> blocks;
        private long blocksAt = Long.MIN_VALUE;

        private Walker(BlockEntity host, BlockEntity core){ this.host = host; this.core = core; }

        public BlockEntity host(){ return host; }
        public boolean assembled(){ return Boolean.TRUE.equals(WalkerAccess.call(core, "isAssembled")); }
        public boolean loaded(){ return assembled() && SablePhysicsBodyApi.isBlockEntityLoaded(host) && nativeCore(host) == core; }
        public boolean powered(){ return Boolean.TRUE.equals(WalkerAccess.call(core, "isPowered")); }
        public boolean parked(){ return flag("parked"); }
        public boolean flying(){ return flag("flying"); }
        public double frameScale(){ return Math.max(0.01D, number("frameScale", 1)); }
        public double rpm(){
            Object speed = WalkerAccess.call(core, "driveSpeed");
            if(!(speed instanceof Number)) speed = WalkerAccess.call(core, "getTheoreticalSpeed");
            return speed instanceof Number val && Double.isFinite(val.doubleValue()) ? Math.abs(val.doubleValue()) : 0;
        }
        public Direction forward(){
            Object facing = WalkerAccess.call(core, "facing");
            if(facing instanceof Direction dir) return dir;
            return core.getBlockState().getProperties().stream().filter(prop -> "facing".equals(prop.getName()))
                    .map(prop -> core.getBlockState().getValue(prop)).filter(Direction.class::isInstance)
                    .map(Direction.class::cast).findFirst().orElse(Direction.NORTH);
        }
        public ScmPilotControl.Profile profile(){
            List<?> legs = walking();
            refreshFeet(legs);
            return new ScmPilotControl.Profile(!legs.isEmpty() && Boolean.TRUE.equals(WalkerAccess.call(
                    WalkerAccess.type("walker.WalkerClimb"), "canClimb", legs)), !legs.isEmpty() && Boolean.TRUE.equals(
                    WalkerAccess.call(WalkerAccess.type("walker.WalkerFlight"), "canFly", legs)), flying());
        }
        public Context context(){
            var profile = profile();
            int arms = (int)legs().stream().filter(leg -> WalkerAccess.flag(leg, "arm")).count();
            return new Context(assembled(), powered(), parked(), flying(), rpm(), (int)number("gear", 0),
                    walking().size(), arms, profile.canClimb(), profile.canFly(),
                    (int)hardware("JetMountBlockEntity").stream().filter(val -> Boolean.TRUE.equals(WalkerAccess.call(val, "hasEngine"))).count(),
                    (int)hardware("JetMountBlockEntity").stream().filter(val -> Boolean.TRUE.equals(WalkerAccess.call(val, "hasSpike"))).count(),
                    hardware("LegJointBlockEntity").size(), hardware("ControlBoardBlockEntity").size(),
                    hardware("ControlDeskBlockEntity").size(), hardware("RedstonePlungerBlockEntity").size(),
                    hardware("ConnectorBlockEntity").size(), hardware("AllayVesselBlockEntity").size(),
                    hardware("SignalLeverBlock$SignalLeverBlockEntity").size());
        }
        public String controlId(){
            var body = SableLevelApi.containing(host);
            return "let_it_walk:" + (body == null ? "" : body.getUniqueId()) + ":" + host.getBlockPos().asLong();
        }
        public boolean same(Walker other){ return other != null && core == other.core; }

        // Preserve native action and gear state across graph nodes evaluated in the same tick
        public void input(int keys){
            if(!loaded()) return;
            long tick = core.getLevel().getGameTime();
            int latch = (int)WalkerAccess.number(WalkerAccess.type("walker.WalkerBrain"), "KEY_LATCH", 0);
            if(WalkerAccess.is(core, "content.AllayVesselBlockEntity")){
                WalkerAccess.call(core, "steer", keys & ~latch, 1D, 1D, tick);
                EXTERNAL_INPUT.put(core, tick);
            }else WalkerAccess.call(core, "receiveInput", keys & ~latch, tick);
        }
        public void move(double forward, double strafe, double turn, int gear, boolean gallop){
            int keys = heldKeys() & ~(15 | 262144 | 128 | (7 << 8));
            keys |= forward > 0.05D ? 1 : forward < -0.05D ? 2 : 0;
            if(Math.abs(strafe) > 0.05D) keys |= 262144 | (strafe > 0 ? 8 : 4);
            keys |= Math.clamp(gear, 0, maxGear()) << 8;
            if(gallop) keys |= 128;
            turn(-turn * 0.04D);
            input(keys);
        }
        public void jump(boolean held){ input(key(heldKeys(), 64, held)); }
        public void dash(boolean held){ input(key(heldKeys(), 65536, held)); }
        public void grab(boolean held){ input(key(heldKeys(), 131072, held)); }
        public void height(double amount){ input(key(key(heldKeys(), 16, amount > 0.05D), 32, amount < -0.05D)); }
        public void stop(){
            if(!loaded()) return;
            input(0);
            set("throttle", 0D);
            set("strafe", 0D);
            set("mouseTurn", 0D);
            lean(0, 0);
            limb(0, 0, 0);
        }
        public void turn(double val){ if(loaded()) WalkerAccess.call(core, "receiveTurn", Math.clamp(val, -1, 1)); }
        public void lean(double roll, double pitch){ if(loaded()) WalkerAccess.call(core, "receiveLean", roll, pitch); }
        public void park(boolean parked){
            if(!loaded() || parked() == parked) return;
            WalkerAccess.set(core, "parked", parked);
            core.setChanged();
            WalkerAccess.call(core, "sendData");
        }
        public void flight(boolean enabled){
            if(!loaded() || enabled == (flying() && !flag("jetsStopping"))) return;
            if(SableLevelApi.containing(host) instanceof ServerSubLevel sub)
                WalkerAccess.call(WalkerAccess.type("walker.WalkerFlight"), "toggle", core, sub, walking(), powered());
        }
        public void limb(int index, int up, int forward){
            if(loaded()) WalkerAccess.call(core, "receiveLimb", Math.clamp(index, 0, legs().size()), up, forward);
        }
        public void climbing(boolean enabled){ if(loaded()) WalkerAccess.set(core, "suctionOff", !enabled); }
        public void aim(int index, int yawSteps, int pitchSteps){
            List<BlockEntity> mounts = hardware("JetMountBlockEntity");
            if(loaded() && index >= 0 && index < mounts.size()) WalkerAccess.call(mounts.get(index), "aim", yawSteps, pitchSteps);
        }
        public void joint(int index, String jointMode, String limbMode, int offset, int offset2){
            List<BlockEntity> joints = hardware("LegJointBlockEntity");
            if(!loaded() || index < 0 || index >= joints.size()) return;
            BlockEntity joint = joints.get(index);
            Object modes = WalkerAccess.call(WalkerAccess.type("content.JointMode"), "values");
            if(modes instanceof Object[] vals) for(Object val : vals) if(val.toString().equalsIgnoreCase(jointMode)) WalkerAccess.call(joint, "setJointMode", val);
            modes = WalkerAccess.call(WalkerAccess.type("content.LimbMode"), "values");
            if(modes instanceof Object[] vals) for(Object val : vals) if(val.toString().equalsIgnoreCase(limbMode)) WalkerAccess.call(joint, "setLimbMode", val);
            WalkerAccess.call(joint, "setRestOffset", Math.clamp(offset, -90, 90));
            WalkerAccess.call(joint, "setRestOffset2", Math.clamp(offset2, -90, 90));
            WalkerAccess.call(WalkerAccess.type("walker.BuiltLegAssembler"), "markEdited");
        }

        public void connectorFacing(int index, Direction direction){
            List<BlockEntity> connectors = hardware("ConnectorBlockEntity");
            if(loaded() && direction != null && direction.getAxis().isHorizontal() && index >= 0 && index < connectors.size())
                WalkerAccess.call(connectors.get(index), "setForward", direction);
        }
        public void signal(int index, int power){
            List<BlockEntity> levers = hardware("SignalLeverBlock$SignalLeverBlockEntity");
            if(!loaded() || index < 0 || index >= levers.size()) return;
            BlockEntity lever = levers.get(index);
            WalkerAccess.call(lever.getBlockState().getBlock(), "setPower", lever.getBlockState(), lever.getLevel(),
                    lever.getBlockPos(), Math.clamp(power, 0, 15), null);
        }

        // Return native panel and power readings without emulating cord wiring or allay energy
        public Map<String, Double> readings(String action, int index, int port){
            String type = switch(action){
                case "control_board" -> "ControlBoardBlockEntity";
                case "control_desk" -> "ControlDeskBlockEntity";
                case "plunger" -> "RedstonePlungerBlockEntity";
                case "allay" -> "AllayVesselBlockEntity";
                case "connector" -> "ConnectorBlockEntity";
                case "signal_lever" -> "SignalLeverBlock$SignalLeverBlockEntity";
                default -> "JetMountBlockEntity";
            };
            List<BlockEntity> blocks = hardware(type);
            if(index < 0 || index >= blocks.size()) return Map.of();
            BlockEntity block = blocks.get(index);
            if("signal_lever".equals(action)) return Map.of("value", (double)block.getBlockState().getValue(
                    net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER));
            if("control_board".equals(action)){
                Object vals = WalkerAccess.call(block, "controls");
                if(vals instanceof int[] controls && port >= 0 && port < controls.length) return Map.of("value", (double)controls[port]);
            }
            Object value = WalkerAccess.call(block, switch(action){
                case "control_desk" -> "portValue";
                case "plunger" -> "input";
                case "allay" -> "power";
                default -> "isPowered";
            }, "control_desk".equals(action) ? new Object[]{Math.clamp(port, 0, 15)} : new Object[0]);
            return Map.of("value", value instanceof Number val ? val.doubleValue() : Boolean.TRUE.equals(value) ? 1D : 0D);
        }

        double number(String name, double fallback){ return WalkerAccess.number(core, name, fallback); }
        boolean flag(String name){ return WalkerAccess.flag(core, name); }
        void set(String name, Object val){ WalkerAccess.set(core, name, val); }
        Object value(String name){ return WalkerAccess.get(core, name); }
        BlockEntity brain(){ return core; }
        List<?> walking(){ return list(WalkerAccess.call(core, "walking")); }
        List<?> legs(){ return list(WalkerAccess.get(core, "legs")); }
        int maxGear(){
            Object gear = WalkerAccess.call(WalkerAccess.type("walker.WalkerBrain"), "maxGear", (float)rpm());
            Object configured = WalkerAccess.call(WalkerAccess.type("WalkersConfig"), "maxGear");
            return Math.clamp(Math.min(gear instanceof Number val ? val.intValue() : 0,
                    configured instanceof Number val ? val.intValue() : 4), 0, 4);
        }
        private int heldKeys(){
            long time = core.getLevel() == null ? -1 : core.getLevel().getGameTime();
            double age = time - number("lastInputTime", -100);
            return age >= 0 && age <= 10 ? (int)number("input", 0) : 0;
        }
        private static int key(int keys, int mask, boolean held){ return held ? keys | mask : keys & ~mask; }
        double gearSpeed(int gear){
            Object speeds = WalkerAccess.get(WalkerAccess.type("walker.WalkerBrain"), "GEAR_SPEED");
            return speeds instanceof double[] vals && gear >= 0 && gear < vals.length ? vals[gear] : 0;
        }
        double baseSpeed(){
            double speed = Double.POSITIVE_INFINITY;
            for(Object leg : walking()){
                Object gait = WalkerAccess.call(leg, "gait");
                Object val = WalkerAccess.call(gait, "speed");
                if(val instanceof Number number) speed = Math.min(speed, number.doubleValue());
            }
            return Double.isFinite(speed) ? speed * frameScale() * (flying() ? WalkerAccess.number(
                    WalkerAccess.type("walker.WalkerFlight"), "FLIGHT_SPEED", 2.5D) : 1) : 0;
        }
        boolean member(UUID id){ return bodyIds().contains(id); }
        Set<UUID> bodyIds(){
            Set<UUID> ids = new LinkedHashSet<>();
            var body = SableLevelApi.containing(host);
            if(body != null) ids.add(body.getUniqueId());
            for(Object leg : legs()){
                Object built = WalkerAccess.get(leg, "built");
                for(Object id : list(WalkerAccess.get(built, "segments"))) if(id instanceof UUID uuid) ids.add(uuid);
                for(Object joint : list(WalkerAccess.get(built, "joints"))){
                    if(WalkerAccess.get(joint, "parent") instanceof UUID id) ids.add(id);
                    if(WalkerAccess.get(joint, "child") instanceof UUID id) ids.add(id);
                }
            }
            return ids;
        }
        private List<BlockEntity> hardware(String name){
            long tick = host.getLevel() == null ? -1 : host.getLevel().getGameTime();
            if(blocks == null || blocksAt != tick){
                List<BlockEntity> found = new ArrayList<>();
                for(UUID id : bodyIds()){
                    var body = SableLevelApi.subLevel(host.getLevel(), id);
                    found.addAll(SubLevelBlockEntityCollector.getBlockEntities(body, val -> true));
                }
                found.sort(java.util.Comparator.comparing(BlockEntity::getBlockPos));
                blocks = List.copyOf(found);
                blocksAt = tick;
            }
            return blocks.stream().filter(val -> WalkerAccess.is(val, "content." + name))
                    .filter(val -> !"ConnectorBlockEntity".equals(name) || !WalkerAccess.is(val, "content.AllayVesselBlockEntity")).toList();
        }
        private void refreshFeet(List<?> legs){
            for(Object leg : legs){
                Object built = WalkerAccess.get(leg, "built");
                Object at = WalkerAccess.call(built, "footBlockPlot");
                if(!(at instanceof BlockPos pos) || core.getLevel() == null || !core.getLevel().isLoaded(pos)) continue;
                Object kind = WalkerAccess.get(core.getLevel().getBlockState(pos).getBlock(), "kind");
                if(kind == null) kind = WalkerAccess.get(WalkerAccess.type("content.LegFootBlock$Kind"), "NORMAL");
                if(kind == null) continue;
                WalkerAccess.set(built, "footKind", kind);
                WalkerAccess.set(built, "footKindKnown", true);
            }
        }
        private static List<?> list(Object val){ return val instanceof List<?> list ? list : List.of(); }
    }
}
