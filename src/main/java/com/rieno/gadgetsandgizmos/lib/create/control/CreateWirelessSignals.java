package com.rieno.gadgetsandgizmos.lib.create.control;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.control.DistanceIndependentLink;
import com.rieno.gadgetsandgizmos.lib.control.FrequencyBinding;
import com.rieno.gadgetsandgizmos.lib.control.WirelessSignalLink;
import com.rieno.gadgetsandgizmos.lib.control.WirelessSignals;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

// Adapt retained controller endpoints to Create without placing Create types in the core contract
public final class CreateWirelessSignals{
    private CreateWirelessSignals(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public static void register(){
        WirelessSignals.register(ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "create"), Link::new);
        com.rieno.gadgetsandgizmos.lib.control.BlockRedstoneSignals.register(
                ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "create"), entity -> {
                    if(!(entity instanceof com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity link)) return null;
                    var state = link.getBlockState();
                    var receiver = com.simibubi.create.content.redstone.link.RedstoneLinkBlock.RECEIVER;
                    return state.hasProperty(receiver) && state.getValue(receiver) ? link.getReceivedSignal() : link.getSignal();
                });
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final class Link implements WirelessSignalLink, DistanceIndependentLink{
        private final boolean input;
        private final BooleanSupplier alive;
        private final Supplier<BlockPos> position;
        private final IntConsumer receive;
        private Couple<RedstoneLinkNetworkHandler.Frequency> key;
        private Level level;
        private boolean registered;
        private int transmitted;

        private Link(boolean input, BooleanSupplier alive, Supplier<BlockPos> position, IntConsumer receive){
            this.input = input; this.alive = alive; this.position = position; this.receive = receive;
        }
        private static Level root(Level level){
            Level root = WorldSpaces.root(level);
            return root == null ? level : root;
        }
        @Override public void refresh(Level source, FrequencyBinding binding){
            Level nextLevel = root(source);
            var nextKey = Couple.create(RedstoneLinkNetworkHandler.Frequency.of(binding.first()),
                    RedstoneLinkNetworkHandler.Frequency.of(binding.second()));
            if(registered && (level != nextLevel || !Objects.equals(key, nextKey) || !registered())) unregister();
            if(!binding.isBound()) unregister();
            key = nextKey;
            if(binding.isBound() && !registered && nextLevel != null){
                level = nextLevel; registered = true;
                Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, this);
                if(input) receive.accept(signal(level));
            }
        }
        @Override public void unregister(){
            if(registered && level != null) Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, this);
            registered = false; level = null;
            if(input) receive.accept(0);
        }
        @Override public boolean registered(){
            if(!registered || level == null || key == null) return false;
            var network = Create.REDSTONE_LINK_NETWORK_HANDLER.networksIn(level).get(key);
            return network != null && network.contains(this);
        }
        @Override public int signal(Level source){
            Level target = root(source);
            if(target == null || key == null) return 0;
            var network = Create.REDSTONE_LINK_NETWORK_HANDLER.getNetworkOf(target, this);
            if(network == null) return 0;
            int signal = 0;
            for(IRedstoneLinkable candidate : network){
                if(candidate == null || candidate == this || !candidate.isAlive() || candidate.getLocation() == null || getLocation() == null) continue;
                signal = Math.max(signal, Mth.clamp(candidate.getTransmittedStrength(), 0, 15));
                if(signal == 15) break;
            }
            return signal;
        }
        @Override public void transmit(int strength){ transmitted = Mth.clamp(strength, 0, 15); }
        @Override public void update(){ if(registered()) Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, this); }
        @Override public int getTransmittedStrength(){ return input ? 0 : transmitted; }
        @Override public void setReceivedStrength(int strength){ if(input) receive.accept(Mth.clamp(strength, 0, 15)); }
        @Override public boolean isListening(){ return input; }
        @Override public boolean isAlive(){ return alive.getAsBoolean(); }
        @Override public Couple<RedstoneLinkNetworkHandler.Frequency> getNetworkKey(){ return key; }
        @Override public BlockPos getLocation(){ return position.get(); }
    }
}
