package com.rieno.gadgetsandgizmos.lib.scm;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.access.ProtectionBypass;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Persist ship owners and player permissions independently of block entity loading
public final class ShipPermissionManager extends SavedData {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final Factory<ShipPermissionManager> FACTORY =
            new Factory<>(ShipPermissionManager::new, ShipPermissionManager::load);

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        VARIABLES
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private final Map<UUID, Claim> claims = new LinkedHashMap<>();
    private final Map<UUID, UUID> roots = new LinkedHashMap<>();
    private MinecraftServer server;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Resolve the saved claims with the current server's permission policy
    public static ShipPermissionManager get(MinecraftServer server){
        ShipPermissionManager manager = server.overworld().getDataStorage()
                .computeIfAbsent(FACTORY, "gadgetsngizmos_ship_permissions");
        manager.server = server;
        return manager;
    }

    // Enable ship permissions on servers and worlds opened to LAN
    public static boolean isEnabled(@Nullable MinecraftServer server){
        return server != null && (!server.isSingleplayer() || server.isPublished());
    }

    // Claim one ship for its placer without replacing an existing owner
    public boolean claim(UUID shipId, UUID ownerId){
        if(!isEnabled(server) || shipId == null || ownerId == null) return false;
        Claim existing = claims.get(shipId);
        if(existing != null) return existing.ownerId.equals(ownerId);
        claims.put(shipId, new Claim(ownerId));
        roots.put(shipId, shipId);
        setDirty();
        return true;
    }

    // Remove the owner, members and linked bodies after a control block is destroyed
    public void unclaim(UUID shipId){
        UUID root = root(shipId);
        if(root == null || claims.remove(root) == null) return;
        roots.entrySet().removeIf(entry -> root.equals(entry.getValue()));
        setDirty();
    }

    // Associate a physically connected sublevel with its controlled root
    public void bind(UUID shipId, UUID subLevelId){
        if(shipId == null || subLevelId == null || !claims.containsKey(shipId)) return;
        if(claims.containsKey(subLevelId) && !shipId.equals(subLevelId)) return;
        UUID existing = roots.get(subLevelId);
        if(existing != null && !existing.equals(shipId) && claims.containsKey(existing)) return;
        if(!shipId.equals(roots.put(subLevelId, shipId))) setDirty();
    }

    // Release bodies that no longer belong to this ship before binding its current bodies
    public void syncBindings(UUID shipId, Set<UUID> subLevelIds){
        if(shipId == null || subLevelIds == null || !claims.containsKey(shipId)) return;
        boolean removed = roots.entrySet().removeIf(entry -> shipId.equals(entry.getValue())
                && !shipId.equals(entry.getKey()) && !subLevelIds.contains(entry.getKey()));
        if(removed) setDirty();
        for(UUID subLevelId : subLevelIds) bind(shipId, subLevelId);
    }

    public @Nullable UUID root(UUID subLevelId){
        return subLevelId == null ? null : roots.getOrDefault(subLevelId, subLevelId);
    }

    public @Nullable UUID owner(UUID subLevelId){
        Claim claim = claims.get(root(subLevelId));
        return claim == null ? null : claim.ownerId;
    }

    // World positions and unclaimed sublevels have no ship permission claim
    public boolean isClaimed(@Nullable UUID subLevelId){
        return subLevelId != null && claims.containsKey(root(subLevelId));
    }

    public boolean isOwner(UUID subLevelId, UUID playerId){
        UUID ownerId = owner(subLevelId);
        return ownerId != null && ownerId.equals(playerId);
    }

    // Permit administrative edits without changing the saved ship owner
    public boolean canManage(UUID subLevelId, UUID playerId){
        return isEnabled(server) && isClaimed(subLevelId) && (isOwner(subLevelId, playerId)
                || ProtectionBypass.isEnabled(server, playerId));
    }

    // Read the saved access mode, defaulting ownerless ships to open
    public boolean isOpen(@Nullable UUID subLevelId){
        Claim claim = claims.get(root(subLevelId));
        return claim == null || claim.open;
    }

    // Closing an ownerless ship assigns ownership to the player closing it
    public boolean setOpen(UUID subLevelId, UUID actorId, boolean open){
        if(!isEnabled(server) || subLevelId == null || actorId == null) return false;
        UUID shipId = root(subLevelId);
        Claim claim = claims.get(shipId);
        if(claim == null){
            if(open) return true;
            if(!claim(shipId, actorId)) return false;
            claim = claims.get(shipId);
        }else if(!canManage(subLevelId, actorId)) return false;
        if(claim.open != open){
            claim.open = open;
            setDirty();
        }
        return true;
    }

    // Keep the former owner's access while transferring management to another player
    public boolean transferOwnership(UUID subLevelId, UUID actorId, UUID ownerId, String prevOwnerName){
        Claim claim = claims.get(root(subLevelId));
        if(claim == null || !canManage(subLevelId, actorId) || ownerId == null
                || ownerId.equals(claim.ownerId)) return false;
        Member prev = new Member();
        prev.name = prevOwnerName == null ? "" : prevOwnerName.strip();
        prev.permissions.addAll(EnumSet.allOf(ShipPermission.class));
        claim.members.put(claim.ownerId, prev);
        claim.members.remove(ownerId);
        claim.ownerId = ownerId;
        setDirty();
        return true;
    }

    // Ignore the permission list while open or in private single player
    public boolean allows(@Nullable UUID subLevelId, UUID playerId, ShipPermission permission){
        if(!isEnabled(server) || subLevelId == null) return true;
        Claim claim = claims.get(root(subLevelId));
        if(claim == null || claim.open) return true;
        if(playerId == null || permission == null) return false;
        if(ProtectionBypass.isEnabled(server, playerId)) return true;
        if(claim.ownerId.equals(playerId) || claim.publicPermissions.contains(permission)) return true;
        Member member = claim.members.get(playerId);
        return member != null && member.permissions.contains(permission);
    }

    // Grant a narrowly scoped action to visitors while keeping the ship closed
    public boolean allowsPublic(UUID subLevelId, ShipPermission permission){
        Claim claim = claims.get(root(subLevelId));
        return claim != null && permission != null && claim.publicPermissions.contains(permission);
    }

    public boolean setPublic(UUID subLevelId, UUID actorId, ShipPermission permission, boolean enabled){
        Claim claim = claims.get(root(subLevelId));
        if(claim == null || actorId == null || permission == null || !canManage(subLevelId, actorId)) return false;
        if(enabled) claim.publicPermissions.add(permission);
        else claim.publicPermissions.remove(permission);
        setDirty();
        return true;
    }

    // Owners and operators bypassing protection may update another player's rights
    public boolean set(UUID subLevelId, UUID actorId, UUID playerId, String name,
                       ShipPermission permission, boolean enabled){
        Claim claim = claims.get(root(subLevelId));
        if(claim == null || actorId == null || !canManage(subLevelId, actorId)
                || playerId == null || playerId.equals(claim.ownerId) || permission == null) return false;
        Member member = claim.members.computeIfAbsent(playerId, ignored -> new Member());
        member.name = name == null ? "" : name.strip();
        if(enabled) member.permissions.add(permission);
        else member.permissions.remove(permission);
        if(member.permissions.isEmpty()) claim.members.remove(playerId);
        setDirty();
        return true;
    }

    public List<MemberView> members(UUID subLevelId){
        Claim claim = claims.get(root(subLevelId));
        if(claim == null) return List.of();
        return claim.members.entrySet().stream().map(entry -> new MemberView(entry.getKey(),
                entry.getValue().name, Set.copyOf(entry.getValue().permissions))).toList();
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        SERIALIZATION
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Save ownership, access modes, members and connected bodies
    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider){
        ListTag rows = new ListTag();
        claims.forEach((shipId, claim) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("Ship", shipId);
            row.putUUID("Owner", claim.ownerId);
            row.putBoolean("Open", claim.open);
            ListTag publicPermissions = new ListTag();
            claim.publicPermissions.forEach(permission -> publicPermissions.add(net.minecraft.nbt.StringTag.valueOf(permission.id())));
            row.put("PublicPermissions", publicPermissions);
            ListTag members = new ListTag();
            claim.members.forEach((playerId, member) -> {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("Player", playerId);
                entry.putString("Name", member.name);
                ListTag permissions = new ListTag();
                member.permissions.forEach(permission -> {
                    CompoundTag value = new CompoundTag();
                    value.putString("Id", permission.id());
                    permissions.add(value);
                });
                entry.put("Permissions", permissions);
                members.add(entry);
            });
            row.put("Members", members);
            ListTag bodies = new ListTag();
            roots.forEach((bodyId, rootId) -> {
                if(!shipId.equals(rootId) || shipId.equals(bodyId)) return;
                CompoundTag body = new CompoundTag();
                body.putUUID("Id", bodyId);
                bodies.add(body);
            });
            row.put("Bodies", bodies);
            rows.add(row);
        });
        tag.put("Claims", rows);
        return tag;
    }

    // Restore saved claims and default legacy access modes to open
    private static ShipPermissionManager load(CompoundTag tag, HolderLookup.Provider provider){
        ShipPermissionManager manager = new ShipPermissionManager();
        ListTag rows = tag.getList("Claims", Tag.TAG_COMPOUND);
        for(int idx = 0; idx < rows.size() && idx < 16384; idx++){
            CompoundTag row = rows.getCompound(idx);
            if(!row.hasUUID("Ship") || !row.hasUUID("Owner")) continue;
            UUID shipId = row.getUUID("Ship");
            Claim claim = new Claim(row.getUUID("Owner"));
            // Older claims become open until an owner closes them through the GUI
            claim.open = !row.contains("Open", Tag.TAG_BYTE) || row.getBoolean("Open");
            ListTag publicPermissions = row.getList("PublicPermissions", Tag.TAG_STRING);
            for(int permissionIdx = 0; permissionIdx < publicPermissions.size(); permissionIdx++){
                ShipPermission permission = ShipPermission.fromId(publicPermissions.getString(permissionIdx));
                if(permission != null) claim.publicPermissions.add(permission);
            }
            ListTag members = row.getList("Members", Tag.TAG_COMPOUND);
            for(int memberIdx = 0; memberIdx < members.size() && memberIdx < 4096; memberIdx++){
                CompoundTag entry = members.getCompound(memberIdx);
                if(!entry.hasUUID("Player")) continue;
                UUID playerId = entry.getUUID("Player");
                if(playerId.equals(claim.ownerId)) continue;
                Member member = new Member();
                member.name = entry.getString("Name");
                ListTag permissions = entry.getList("Permissions", Tag.TAG_COMPOUND);
                for(int permissionIdx = 0; permissionIdx < permissions.size(); permissionIdx++){
                    ShipPermission permission = ShipPermission.fromId(permissions.getCompound(permissionIdx).getString("Id"));
                    if(permission != null) member.permissions.add(permission);
                }
                if(!member.permissions.isEmpty()) claim.members.put(playerId, member);
            }
            manager.claims.put(shipId, claim);
            manager.roots.put(shipId, shipId);
            ListTag bodies = row.getList("Bodies", Tag.TAG_COMPOUND);
            for(int bodyIdx = 0; bodyIdx < bodies.size() && bodyIdx < 4096; bodyIdx++){
                CompoundTag body = bodies.getCompound(bodyIdx);
                if(body.hasUUID("Id")) manager.roots.put(body.getUUID("Id"), shipId);
            }
        }
        return manager;
    }

    public record MemberView(UUID playerId, String name, Set<ShipPermission> permissions){}

    private static final class Claim {
        // Current owner and saved access mode
        private UUID ownerId;
        private boolean open = true;
        private final Set<ShipPermission> publicPermissions = EnumSet.noneOf(ShipPermission.class);
        private final Map<UUID, Member> members = new LinkedHashMap<>();
        private Claim(UUID ownerId){ this.ownerId = ownerId; }
    }

    private static final class Member {
        private String name = "";
        private final EnumSet<ShipPermission> permissions = EnumSet.noneOf(ShipPermission.class);
    }
}
