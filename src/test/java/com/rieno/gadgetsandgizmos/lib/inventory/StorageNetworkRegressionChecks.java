package com.rieno.gadgetsandgizmos.lib.inventory;

import java.util.*;

public final class StorageNetworkRegressionChecks{
    private StorageNetworkRegressionChecks(){}
    public static void main(String[] args){
        var groups = new StorageNetworkGroups(); String first = groups.create("Cargo"), second = groups.create("Fuel");
        groups.members(first, List.of("cargo", "shared")); groups.members(second, List.of("fuel", "shared"));
        var restored = new StorageNetworkGroups(); restored.read(groups.toTag());
        require(restored.toTag().equals(groups.toTag()), "Group names or overlapping assignments changed after reload");
        var partitions = restored.partition(List.of("cargo", "fuel", "shared", "unassigned"), value -> value);
        var network = StorageNetworkIndex.build(partitions, value -> value);
        require(new HashSet<>(network.get("cargo")).equals(Set.of("cargo", "shared")), "Cargo group leaked into fuel through shared storage");
        require(new HashSet<>(network.get("fuel")).equals(Set.of("fuel", "shared")), "Fuel group leaked into cargo");
        require(new HashSet<>(network.get("shared")).equals(Set.of("cargo", "fuel", "shared")), "Shared storage cannot reach each assigned group");
        require(network.get("unassigned").equals(List.of("unassigned")), "Unassigned storage lost its default network");
        System.out.println("PASS: Named groups survive reload, support shared storage, and retain separate visibility");

        var legacy = StorageNetworkIndex.build(List.of(new StorageNetworkGroups.Partition<>(List.of("one", "two"), false),
                new StorageNetworkGroups.Partition<>(List.of("two", "three"), false)), value -> value);
        require(legacy.values().stream().allMatch(values -> new HashSet<>(values).equals(Set.of("one", "two", "three"))), "Legacy overlapping network formation changed");
        System.out.println("PASS: Default networks retain existing transitive connections");

        var blocked = ContainerStorageNetworks.Purpose.STORAGE.partitions(List.of("cargo", "fuel"), false,
                values -> { throw new AssertionError("An unpowered source still formed a storage network"); });
        require(blocked.isEmpty(), "Missing Ender Link formed an ordinary network");
        var powered = ContainerStorageNetworks.Purpose.STORAGE.partitions(List.of("cargo", "fuel", "shared"), true,
                values -> restored.partition(values, value -> value));
        require(StorageNetworkIndex.build(powered, value -> value).get("cargo").size() == 2, "Powered link ignored group assignments");
        System.out.println("PASS: Ordinary network formation follows the source gate and current group assignments");

        var logistics = ContainerStorageNetworks.Purpose.LOGISTICS.partitions(List.of("cargo", "fuel", "shared"), false,
                values -> { throw new AssertionError("SCM logistics consulted Smart Storage configuration"); });
        require(StorageNetworkIndex.build(logistics, value -> value).values().stream().allMatch(values -> values.size() == 3), "SCM logistics was restricted or partitioned");
        System.out.println("PASS: Logistics bypasses Ender Link requirements and storage partitions");

        restored.remove(first); var afterRemoval = restored.partition(List.of("cargo", "fuel", "shared", "unassigned"), value -> value);
        var removed = StorageNetworkIndex.build(afterRemoval, value -> value);
        require(new HashSet<>(removed.get("cargo")).equals(Set.of("cargo", "unassigned")), "Deleting a group stranded its members");
        require(!removed.get("fuel").contains("cargo"), "Deleting one group modified another group");
        System.out.println("PASS: Group removal returns only unassigned storage to the default network");

        var copied = new StorageNetworkGroups(); copied.read(groups.toTag()); copied.rename(first, "Renamed"); copied.members(first, List.of("cargo"));
        copied.mergeMissing(groups);
        require(copied.get(first).name().equals("Renamed") && copied.get(first).members().equals(Set.of("cargo")), "Inserted cassette overrode ACC settings");
        require(groups.get(first).members().contains("shared"), "Editing pulled groups mutated the cassette");
        System.out.println("PASS: Controller overrides and pulled copies remain independent of removable media");
        System.out.println("All six storage network regression checks passed.");
    }
    private static void require(boolean condition, String message){ if(!condition) throw new AssertionError(message); }
}
