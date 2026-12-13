package com.rieno.gadgetsandgizmos.lib.kinetics;

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelCollisionOverrides;
import com.rieno.gadgetsandgizmos.lib.probe.*;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.joml.Vector3d;
import java.util.*;
import java.util.function.*;

// Persist and expose upgrades for registered bearing implementations without knowing their block classes
public final class BearingAttachments{
    public static final String DATA_KEY = "GadgetsNGizmosBearing";
    public static final double MAX_OFFSET = 8;
    private static final List<Binding<?>> BINDINGS = new ArrayList<>();
    private static final Set<ResourceLocation> MAGNETS = new HashSet<>();
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> WRENCHES = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "tools/wrench"));
    private record Applied(Set<UUID> children, boolean ignored){}
    private static final Map<BlockEntity, Applied> CHILDREN = Collections.synchronizedMap(new WeakHashMap<>());
    private static BiPredicate<Player, BlockEntity> access = (player, target) -> player.mayBuild();
    private static boolean installed;
    private BearingAttachments(){}

    public record Head(String key, UUID childId, BlockPos linkPos, Direction facing, double anchorDistance){}

    public static <T extends BlockEntity> void register(Class<T> type, Function<T, Collection<UUID>> children, Consumer<T> changed){
        register(type, children, changed, List.of(""), target -> List.of());
    }
    public static <T extends BlockEntity> void registerHeads(Class<T> type, List<String> keys,
            Function<T, Collection<Head>> heads, Consumer<T> changed){
        register(type, target -> heads.apply(target).stream().map(Head::childId).filter(Objects::nonNull).toList(), changed, keys, heads);
    }
    private static <T extends BlockEntity> void register(Class<T> type, Function<T, Collection<UUID>> children,
            Consumer<T> changed, List<String> keys, Function<T, Collection<Head>> heads){
        if(BINDINGS.stream().anyMatch(binding -> binding.type == type)) return;
        BINDINGS.add(new Binding<>(type, children, changed, List.copyOf(keys), heads));
        if(installed) return;
        installed = true;
        BlockEntityDataAdapterRegistry.register(200, new Adapter());
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, BearingAttachments::rightClick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, BearingAttachments::leftClick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> { CHILDREN.clear(); SubLevelCollisionOverrides.clear(event.getServer()); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> {
            if(event.getLevel() instanceof net.minecraft.world.level.Level level) SubLevelCollisionOverrides.clear(level);
        });
    }
    public static void registerMagnet(ResourceLocation item){ MAGNETS.add(Objects.requireNonNull(item)); }
    public static void accessPolicy(BiPredicate<Player, BlockEntity> policy){ access = Objects.requireNonNull(policy); }
    public static boolean supported(BlockEntity target){ return binding(target) != null; }
    public static CompoundTag state(BlockEntity target){ return target.getPersistentData().getCompound(DATA_KEY); }
    public static boolean maglev(BlockEntity target){ return supported(target) && state(target).getBoolean("Maglev"); }
    public static Vec3 offset(BlockEntity target){
        return offset(target, "");
    }
    public static Vec3 offset(BlockEntity target, String head){
        if(!maglev(target)) return Vec3.ZERO;
        var data = state(target);
        if(!head.isEmpty() && data.getCompound("Heads").contains(head)) data = data.getCompound("Heads").getCompound(head);
        return new Vec3(limit(data.getDouble("OffsetX")), limit(data.getDouble("OffsetY")), limit(data.getDouble("OffsetZ")));
    }
    public static Vector3d offsetAnchor(BlockEntity target, Vector3d anchor){
        return offsetAnchor(target, "", anchor);
    }
    public static Vector3d offsetAnchor(BlockEntity target, String head, Vector3d anchor){
        Vec3 offset = offset(target, head); return anchor.add(offset.x, offset.y, offset.z);
    }
    public static Collection<Head> heads(BlockEntity target){
        var binding = binding(target); return binding == null ? List.of() : binding.heads(target);
    }
    public static boolean linkAnchored(BlockEntity link){ return link != null && state(link).getBoolean("Anchored"); }
    private static void updateLinks(BlockEntity target, Binding<?> binding){
        for(var head : binding.heads(target)){
            if(head.linkPos() == null || !target.getLevel().hasChunkAt(head.linkPos())) continue;
            var link = target.getLevel().getBlockEntity(head.linkPos());
            if(link == null || linkAnchored(link) == maglev(target)) continue;
            var data = state(link).copy(); data.putBoolean("Anchored", maglev(target));
            link.getPersistentData().put(DATA_KEY, data); link.setChanged();
            if(link instanceof SmartBlockEntity smart) smart.notifyUpdate();
        }
    }
    public static Component displayName(BlockEntity target){
        Component name = target.getBlockState().getBlock().getName();
        return maglev(target) ? Component.translatable("gadgetsngizmos.bearing.maglev_name", name) : name;
    }
    public static boolean addTooltip(BlockEntity target, List<Component> tooltip){
        if(!maglev(target)) return false;
        tooltip.add(Component.literal("    ").append(Component.translatable("gadgetsngizmos.bearing.maglev")).withStyle(net.minecraft.ChatFormatting.AQUA)); return true;
    }
    public static boolean convert(BlockEntity target, ItemStack magnet){
        if(!supported(target) || maglev(target) || !MAGNETS.contains(BuiltInRegistries.ITEM.getKey(magnet.getItem()))) return false;
        var data = state(target).copy(); data.putBoolean("Maglev", true);
        data.putString("Magnet", BuiltInRegistries.ITEM.getKey(magnet.getItem()).toString()); save(target, data); return true;
    }
    public static ItemStack removeMagnet(BlockEntity target){
        if(!maglev(target)) return ItemStack.EMPTY;
        ResourceLocation id = ResourceLocation.tryParse(state(target).getString("Magnet"));
        if(id == null || !BuiltInRegistries.ITEM.containsKey(id)) return ItemStack.EMPTY;
        var data = state(target).copy(); data.putBoolean("Maglev", false);
        data.remove("OffsetX"); data.remove("OffsetY"); data.remove("OffsetZ");
        data.remove("Heads");
        save(target, data); return new ItemStack(BuiltInRegistries.ITEM.get(id));
    }
    public static void tick(BlockEntity target){
        var binding = binding(target);
        if(binding == null || target.getLevel() == null) return;
        var level = target.getLevel();
        if(!level.isClientSide) updateLinks(target, binding);
        Set<UUID> next = new HashSet<>();
        for(UUID id : binding.children(target)) if(id != null) next.add(id);
        boolean ignore = state(target).getBoolean("IgnoreCollisions");
        Applied previous = CHILDREN.getOrDefault(target, new Applied(Set.of(), false));
        Applied current = new Applied(Set.copyOf(next), ignore);
        if(previous.equals(current)) return;
        CHILDREN.put(target, current);
        next.addAll(previous.children());
        refreshCollisions(level, next);
    }
    public static void release(BlockEntity target){
        Applied previous = CHILDREN.remove(target);
        if(previous != null && target.getLevel() != null)
            refreshCollisions(target.getLevel(), previous.children());
    }
    private static void refreshCollisions(net.minecraft.world.level.Level level, Set<UUID> bodies){
        synchronized(CHILDREN){
            for(UUID id : bodies){
                boolean ignored = CHILDREN.entrySet().stream().anyMatch(entry -> !entry.getKey().isRemoved()
                        && entry.getKey().getLevel() == level && entry.getValue().ignored() && entry.getValue().children().contains(id));
                SubLevelCollisionOverrides.set(level, id, ignored);
            }
        }
    }
    public static boolean write(BlockEntity target, String port, GraphValue value){
        if(!supported(target)) return false;
        var data = state(target).copy();
        if("ignore_collisions".equals(port)) data.putBoolean("IgnoreCollisions", value.asBoolean());
        else if(maglev(target) && offsetPort(binding(target), port)){
            double number = value.asNumber(); if(!Double.isFinite(number)) throw new IllegalArgumentException("Head offsets must be finite");
            String axis = "Offset" + port.substring(port.length() - 1).toUpperCase(Locale.ROOT);
            String key = port.substring(0, port.indexOf("head_offset_"));
            if(key.isEmpty()){
                data.putDouble(axis, limit(number));
                var heads = data.getCompound("Heads");
                for(String head : heads.getAllKeys()) heads.getCompound(head).putDouble(axis, limit(number));
            }else{
                key = key.substring(0, key.length() - 1);
                var heads = data.getCompound("Heads");
                var head = heads.contains(key) ? heads.getCompound(key) : new CompoundTag();
                if(!heads.contains(key)) for(String old : List.of("OffsetX", "OffsetY", "OffsetZ")) head.putDouble(old, data.getDouble(old));
                head.putDouble(axis, limit(number)); heads.put(key, head); data.put("Heads", heads);
            }
        }else return false;
        if(data.equals(state(target))) return false;
        save(target, data); return true;
    }
    private static double limit(double value){ return Double.isFinite(value) ? Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, value)) : 0; }
    private static boolean offsetPort(Binding<?> binding, String port){
        if(Set.of("head_offset_x", "head_offset_y", "head_offset_z").contains(port)) return true;
        for(String key : binding.keys) if(!key.isEmpty() && Set.of(key + "_head_offset_x", key + "_head_offset_y", key + "_head_offset_z").contains(port)) return true;
        return false;
    }
    private static List<Vec3> offsets(BlockEntity target){
        var binding = binding(target); return binding == null ? List.of() : binding.keys.stream().map(key -> offset(target, key)).toList();
    }
    private static void save(BlockEntity target, CompoundTag data){
        var previous = offsets(target); boolean wasMaglev = maglev(target);
        target.getPersistentData().put(DATA_KEY, data); target.setChanged();
        var binding = binding(target);
        if(binding != null && (!previous.equals(offsets(target)) || wasMaglev != maglev(target)) && target.getLevel() instanceof ServerLevel) binding.changed(target);
        tick(target);
        if(target instanceof SmartBlockEntity smart) smart.notifyUpdate();
    }
    private static Binding<?> binding(BlockEntity target){
        if(target == null) return null;
        Binding<?> found = null;
        for(var binding : BINDINGS) if(binding.type.isInstance(target) && (found == null || found.type.isAssignableFrom(binding.type))) found = binding;
        return found;
    }
    private record Binding<T extends BlockEntity>(Class<T> type, Function<T, Collection<UUID>> childIds,
            Consumer<T> refresh, List<String> keys, Function<T, Collection<Head>> headData){
        Collection<UUID> children(BlockEntity target){ return childIds.apply(type.cast(target)); }
        void changed(BlockEntity target){ refresh.accept(type.cast(target)); }
        Collection<Head> heads(BlockEntity target){ return headData.apply(type.cast(target)); }
    }
    private static void rightClick(PlayerInteractEvent.RightClickBlock event){
        var target = event.getLevel().getBlockEntity(event.getPos()); var stack = event.getItemStack();
        if(!supported(target) || maglev(target) || !MAGNETS.contains(BuiltInRegistries.ITEM.getKey(stack.getItem())) || !access.test(event.getEntity(), target)) return;
        event.setCanceled(true); event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if(!event.getLevel().isClientSide && convert(target, stack) && !event.getEntity().getAbilities().instabuild) stack.shrink(1);
    }
    private static void leftClick(PlayerInteractEvent.LeftClickBlock event){
        if(event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START
                && event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.CLIENT_HOLD) return;
        var target = event.getLevel().getBlockEntity(event.getPos());
        if(!maglev(target) || !access.test(event.getEntity(), target)) return;
        if(!(event.getItemStack().getItem() instanceof com.simibubi.create.content.equipment.wrench.WrenchItem)
                && !event.getItemStack().is(WRENCHES)) return;
        event.setCanceled(true);
        if(!event.getLevel().isClientSide){
            ItemStack refund = removeMagnet(target);
            if(!refund.isEmpty() && !event.getEntity().addItem(refund)) event.getEntity().drop(refund, false);
        }
    }
    private static final class Adapter implements BlockEntityDataAdapter<BlockEntity>{
        @Override public Class<BlockEntity> targetType(){ return BlockEntity.class; }
        @Override public boolean supports(BlockEntity target){ return supported(target); }
        @Override public boolean isSupplemental(){ return true; }
        @Override public BlockEntityDataPort port(BlockEntity target, String id){
            var descriptor = BlockEntityDataAdapter.super.port(target, id);
            if(descriptor != null) return descriptor;
            return maglev(target) && Set.of("head_offset_x", "head_offset_y", "head_offset_z").contains(id)
                    ? BlockEntityDataPort.readWrite(id, "number") : null;
        }
        @Override public long schemaRevision(BlockEntity target){ return maglev(target) ? 3 + binding(target).keys.size() : 1; }
        @Override public List<BlockEntityDataPort> ports(BlockEntity target){
            var ports = new ArrayList<>(List.of(BlockEntityDataPort.readWrite("ignore_collisions", "boolean"), BlockEntityDataPort.readable("maglev", "boolean")));
            if(maglev(target)) for(String key : binding(target).keys) for(String axis : List.of("x", "y", "z"))
                ports.add(BlockEntityDataPort.readWrite((key.isEmpty() ? "" : key + "_") + "head_offset_" + axis, "number"));
            return ports;
        }
        @Override public GraphValue read(BlockEntity target, String port){
            if(offsetPort(binding(target), port)){
                String key = port.substring(0, port.indexOf("head_offset_"));
                Vec3 offset = offset(target, key.isEmpty() ? "" : key.substring(0, key.length() - 1));
                return GraphValue.number(port.endsWith("x") ? offset.x : port.endsWith("y") ? offset.y : offset.z);
            }
            return switch(port){
                case "ignore_collisions" -> GraphValue.bool(state(target).getBoolean("IgnoreCollisions"));
                case "maglev" -> GraphValue.bool(maglev(target));
                case "head_offset_x" -> GraphValue.number(offset(target).x);
                case "head_offset_y" -> GraphValue.number(offset(target).y);
                case "head_offset_z" -> GraphValue.number(offset(target).z);
                default -> null;
            };
        }
        @Override public boolean write(BlockEntity target, String port, GraphValue value){ return BearingAttachments.write(target, port, value); }
    }
}
