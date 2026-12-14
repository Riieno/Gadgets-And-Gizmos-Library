package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import java.util.*;
import java.util.function.Function;

// Retain named, overlapping storage selections independently of their host's graph and runtime state.
public final class StorageNetworkGroups{
    public static final int MAX_GROUPS = 64;
    public static final int MAX_MEMBERS = 16_384;
    public record Group(String id, String name, Set<String> members){
        public Group{ members = Collections.unmodifiableSet(new LinkedHashSet<>(members)); }
    }
    public record Partition<T>(List<T> members, boolean isolated){
        public Partition{ members = List.copyOf(members); }
    }
    private final Map<String, Group> groups = new LinkedHashMap<>();
    public List<Group> groups(){ return List.copyOf(groups.values()); }
    public Group get(String id){ return groups.get(id); }
    public void mergeMissing(StorageNetworkGroups other){
        for(Group incoming : other.groups()) if(!groups.containsKey(incoming.id()) && groups.size() < MAX_GROUPS) groups.put(incoming.id(), incoming);
    }
    public void merge(StorageNetworkGroups other){
        Map<String, Group> next = new LinkedHashMap<>(groups);
        for(Group incoming : other.groups()){
            Group saved = next.get(incoming.id());
            if(saved == null){
                if(next.size() >= MAX_GROUPS) throw new IllegalArgumentException("Too many storage networks");
                next.put(incoming.id(), incoming);
            }else{
                Set<String> members = new LinkedHashSet<>(saved.members()); members.addAll(incoming.members());
                if(members.size() > MAX_MEMBERS) throw new IllegalArgumentException("Too many network members");
                next.put(saved.id(), new Group(saved.id(), saved.name(), members));
            }
        }
        groups.clear(); groups.putAll(next);
    }
    public String create(String name){
        if(groups.size() >= MAX_GROUPS) throw new IllegalArgumentException("Too many storage networks");
        String id = UUID.randomUUID().toString(); groups.put(id, new Group(id, name(name), Set.of())); return id;
    }
    public void rename(String id, String name){ Group group = require(id); groups.put(id, new Group(id, name(name), group.members())); }
    public void remove(String id){ groups.remove(id); }
    public void members(String id, Collection<String> members){
        if(members.size() > MAX_MEMBERS) throw new IllegalArgumentException("Too many network members");
        if(members.stream().anyMatch(value -> value == null || value.isBlank() || value.length() > 512)) throw new IllegalArgumentException("Invalid network member");
        Group group = require(id); groups.put(id, new Group(id, group.name(), new LinkedHashSet<>(members)));
    }
    public <T> List<Partition<T>> partition(List<T> values, Function<T, String> identity){
        List<Partition<T>> result = new ArrayList<>(); Set<String> assigned = new HashSet<>();
        for(Group group : groups.values()){
            List<T> members = values.stream().filter(value -> group.members().contains(identity.apply(value))).toList();
            if(!members.isEmpty()) result.add(new Partition<>(members, true));
            assigned.addAll(group.members());
        }
        List<T> defaults = values.stream().filter(value -> !assigned.contains(identity.apply(value))).toList();
        if(!defaults.isEmpty()) result.add(new Partition<>(defaults, false));
        return List.copyOf(result);
    }
    public CompoundTag toTag(){
        CompoundTag root = new CompoundTag(); ListTag list = new ListTag();
        for(Group group : groups.values()){
            CompoundTag tag = new CompoundTag(); tag.putString("Id", group.id()); tag.putString("Name", group.name());
            ListTag members = new ListTag(); group.members().forEach(value -> members.add(StringTag.valueOf(value))); tag.put("Members", members); list.add(tag);
        }
        root.put("Groups", list); return root;
    }
    public void read(CompoundTag root){
        Map<String, Group> next = new LinkedHashMap<>();
        ListTag list = root.getList("Groups", Tag.TAG_COMPOUND);
        if(list.size() > MAX_GROUPS) throw new IllegalArgumentException("Too many storage networks");
        for(Tag entry : list){
            CompoundTag tag = (CompoundTag)entry; String id = UUID.fromString(tag.getString("Id")).toString();
            ListTag raw = tag.getList("Members", Tag.TAG_STRING); Set<String> members = new LinkedHashSet<>();
            if(raw.size() > MAX_MEMBERS) throw new IllegalArgumentException("Too many network members");
            for(Tag value : raw){ String member = value.getAsString(); if(member.isBlank() || member.length() > 512) throw new IllegalArgumentException("Invalid network member"); members.add(member); }
            if(next.putIfAbsent(id, new Group(id, name(tag.getString("Name")), members)) != null) throw new IllegalArgumentException("Duplicate storage network");
        }
        groups.clear(); groups.putAll(next);
    }
    private Group require(String id){ Group value = groups.get(id); if(value == null) throw new IllegalArgumentException("Unknown storage network"); return value; }
    private static String name(String value){
        if(value == null || value.isBlank() || value.strip().length() > 64 || value.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("Invalid network name");
        return value.strip();
    }
}
