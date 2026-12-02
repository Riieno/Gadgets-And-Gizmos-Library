package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.control.BlockRedstoneSignals;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Check saved filters, overlapping body categories and physical redstone face conventions
public final class CameraFilterChecks{
    private static int checks;

    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        UUID body = UUID.randomUUID();
        var stone = Blocks.STONE.defaultBlockState();
        var unrestricted = new ViewRaycast.Filter(Set.of(), false);
        check(unrestricted.accepts(stone, null), "Empty legacy blacklists allow terrain");
        check(unrestricted.accepts(stone, body, true), "Empty legacy blacklists allow bearing bodies");
        check(!new ViewRaycast.Filter(Set.of(), true).accepts(stone, null), "Empty legacy allowlists reject terrain");
        var legacy = ViewRaycast.Filter.fromValue(GraphValue.string("Sub-levels,Players"), true);
        check(legacy.allowsCategory(ViewRaycast.Category.PLAYERS), "Saved category labels remain valid");
        check(legacy.accepts(stone, body, false), "Saved allowlists retain ordinary bodies");
        check(!legacy.accepts(stone, null), "Saved allowlists still reject unlisted terrain");
        var mixed = ViewRaycast.Filter.fromValue(GraphValue.string("deny:blocks,allow:sub_levels,deny:bearings"), false);
        check(!mixed.accepts(stone, null), "Terrain can be denied independently");
        check(mixed.accepts(stone, body, false), "Ordinary bodies can be allowed independently");
        check(!mixed.accepts(stone, body, true), "A denied bearing excludes every block of its body");
        check(!mixed.allowsCategory(ViewRaycast.Category.BEARINGS), "The selector reflects an explicit bearing denial");
        var bearingOnly = unrestricted.withCategory(ViewRaycast.Category.SUB_LEVELS, false)
                .withCategory(ViewRaycast.Category.BEARINGS, true);
        check(!bearingOnly.accepts(stone, body, false), "A broad body denial excludes ordinary bodies");
        check(bearingOnly.accepts(stone, body, true), "An explicit bearing allowance overrides the broader body denial");
        var inherited = unrestricted.withCategory(ViewRaycast.Category.SUB_LEVELS, false);
        check(!inherited.allowsCategory(ViewRaycast.Category.BEARINGS), "Bearings inherit the broad category until explicitly configured");
        var custom = ViewRaycast.Filter.fromValue(GraphValue.string("minecraft:stone,#minecraft:logs," + body), false);
        var updated = custom.withCategory(ViewRaycast.Category.PLAYERS, false);
        check(updated.entries().containsAll(custom.entries()), "Changing a radio choice preserves custom IDs, tags and UUIDs");
        check(!updated.accepts(stone, null), "Custom block denials survive category edits");
        check(updated.equals(ViewRaycast.Filter.fromValue(GraphValue.string(updated.asText()), false)), "Mixed entries survive saved text round trips");
        var list = ViewRaycast.Filter.fromValue(GraphValue.list(List.of(GraphValue.string("deny:Passive Mobs"),
                GraphValue.string("allow:Players"))), false);
        check(!list.allowsCategory(ViewRaycast.Category.PASSIVE_MOBS), "Graph lists support per-item rules and labels");
        check(list.allowsCategory(ViewRaycast.Category.PLAYERS), "Graph lists preserve explicit allowances");
        var customBearing = new ViewRaycast.Filter(Set.of(body.toString()), false).withCategory(ViewRaycast.Category.BEARINGS, true);
        check(!customBearing.accepts(stone, body, true), "Specific saved UUID denials survive a broad bearing allowance");
        var legacyBodyDenial = new ViewRaycast.Filter(Set.of("sub_levels"), false).withCategory(ViewRaycast.Category.BEARINGS, true);
        check(legacyBodyDenial.accepts(stone, body, true), "Bearing allowances override legacy broad body denials");
        var changedLegacy = new ViewRaycast.Filter(Set.of("blocks"), false).withCategory(ViewRaycast.Category.BLOCKS, true);
        check(changedLegacy.accepts(stone, null), "An explicit radio choice replaces its own saved category denial");
        var data = new net.minecraft.nbt.CompoundTag();
        var defaults = new net.minecraft.nbt.CompoundTag();
        var mode = new net.minecraft.nbt.CompoundTag();
        var payload = new net.minecraft.nbt.CompoundTag();
        mode.putString("Type", "string");
        payload.putString("Value", "allowlist");
        mode.put("Payload", payload);
        defaults.put("filter_type", mode);
        data.put("Defaults", defaults);
        check(GraphViewFilters.read(data, GraphValue.string("players")).allowlist(), "Saved global modes survive removal of the visible selector");
        check(!GraphViewFilters.read(data, GraphValue.string("players"), GraphValue.string("blacklist")).allowlist(), "Existing mode wires override saved modes");
        record Edge(String id, String fromNode, String fromPort, String toNode, String toPort)
                implements com.rieno.gadgetsandgizmos.lib.graph.GraphModel.Edge{}
        GraphViewFilters.retainLegacyInput("camera", data, List.of(new Edge("wire", "source", "value", "camera", "filter_type")));
        check(data.getCompound("DynamicInputs").contains("filter_type"), "Existing mode wires retain their port");
        check(!GraphViewFilters.read(data, GraphValue.string("players"), GraphValue.string("")).allowlist(), "Empty legacy wire values retain their original blacklist behavior");
        GraphViewFilters.retainLegacyInput("camera", data, List.of());
        check(!data.getCompound("DynamicInputs").contains("filter_type"), "Unwired nodes omit the retired mode selector");
        for(Direction face : Direction.values()){
            Direction query = face.getOpposite();
            check(BlockRedstoneSignals.outputFace(query) == face, "A Minecraft neighbour query resolves to " + face);
            check(BlockPos.ZERO.relative(face).relative(query).equals(BlockPos.ZERO), "Input sampling returns from the selected neighbour on " + face);
        }
        System.out.println("Camera/redstone checks passed: " + checks);
    }

    private static void check(boolean val, String message){
        if(!val) throw new AssertionError(message);
        checks++;
    }
}
