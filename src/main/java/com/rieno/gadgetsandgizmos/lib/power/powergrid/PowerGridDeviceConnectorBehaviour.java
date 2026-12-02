package com.rieno.gadgetsandgizmos.lib.power.powergrid;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.power.ElectricalStorage;
import com.rieno.gadgetsandgizmos.lib.power.ElectricalConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.patryk3211.powergrid.electricity.base.ElectricBehaviour;
import org.patryk3211.powergrid.electricity.base.IElectricEntity;
import org.patryk3211.powergrid.electricity.deviceconnector.BridgeElectricBehaviour;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlockEntity;
import org.patryk3211.powergrid.electricity.febridge.IFEBridgeHandler;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.utility.Lang;
import org.patryk3211.powergrid.utility.Unit;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

// Use shared storage only on opted-in hosts; ordinary Device Connectors retain their native adapter
public final class PowerGridDeviceConnectorBehaviour extends BridgeElectricBehaviour{
    private PowerGridStorageCircuit circuit;
    private PowerGridConsumerCircuit consumerCircuit;
    private boolean shared;
    private long legacyEnergy;
    private boolean syncedShared;
    private double syncedWatts, syncedVolts, syncedAmps;
    private long syncedStored;

    public PowerGridDeviceConnectorBehaviour(DeviceConnectorBlockEntity host, Supplier<ElectricWire> wire){
        super(host, host.getBlockPos().relative(host.getBlockState().getValue(DeviceConnectorBlock.FACING)), wire);
        // Both sides install the appender so the shared readings keep a fixed packet layout
        setSyncAppender(new SyncAppender(){
            @Override public void writeToSync(FriendlyByteBuf buf){
                var storage = shared ? PowerGridDeviceConnectors.host(blockEntity) : null;
                buf.writeBoolean(shared);
                buf.writeDouble(watts());
                buf.writeDouble(volts());
                buf.writeDouble(amps());
                buf.writeVarLong(storage == null ? storedEnergy() : Math.max(0, storage.electricalStorage().getEnergyStored()));
            }

            @Override public void readFromSync(FriendlyByteBuf buf){
                syncedShared = buf.readBoolean();
                syncedWatts = buf.readDouble();
                syncedVolts = buf.readDouble();
                syncedAmps = buf.readDouble();
                syncedStored = buf.readVarLong();
            }
        });
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public boolean shared(){ return shared; }
    public void buildCircuit(IElectricEntity.CircuitBuilder builder){
        if(consumerCircuit != null) consumerCircuit.build(builder);
        else circuit.build(builder);
    }
    public double watts(){ return client() ? syncedWatts : consumerCircuit != null ? consumerCircuit.watts() : circuit == null ? 0 : circuit.watts(); }
    public double volts(){ return client() ? syncedVolts : consumerCircuit != null ? consumerCircuit.volts() : circuit == null ? 0 : circuit.volts(); }
    public double amps(){ return client() ? syncedAmps : consumerCircuit != null ? consumerCircuit.amps() : circuit == null ? 0 : circuit.amps(); }

    // Describe the shared storage connector with Power Grid's own goggle wording
    public boolean addGoggleTooltip(List<Component> tooltip){
        if(!shared && !syncedShared) return false;
        double watts = Math.abs(watts());
        double volts = Math.abs(volts());
        double ratio = IFEBridgeHandler.wattToFE();
        double rate = Double.isFinite(ratio) && ratio > 0 ? watts * ratio : 0;
        long stored = client() ? syncedStored : storedEnergy();
        Lang.translate("gui.device_connector.info_header").forGoggles(tooltip);
        Lang.translate("gui.device_connector.supplying").style(ChatFormatting.GRAY).forGoggles(tooltip);
        Lang.number(rate).add(Component.literal(" ")).add(Lang.translate("gui.device_connector.supplying.unit"))
                .style(ChatFormatting.AQUA)
                .add(Lang.translate("gui.device_connector.for").add(Lang.numberConstant(watts)).add(Component.literal(" "))
                        .add(Unit.POWER.get()).style(ChatFormatting.DARK_GRAY))
                .forGoggles(tooltip, 1);
        Lang.translate("gui.device_connector.buffered").style(ChatFormatting.GRAY).forGoggles(tooltip);
        Lang.number(stored).add(Component.literal(" ")).add(Lang.translate("gui.device_connector.buffered.unit"))
                .style(ChatFormatting.AQUA)
                .add(Lang.translate("gui.device_connector.for").add(Lang.numberConstant(volts)).add(Component.literal(" "))
                        .add(Unit.VOLTAGE.get()).style(ChatFormatting.DARK_GRAY))
                .forGoggles(tooltip, 1);
        return true;
    }

    @Override public void initialize(){
        var consumer = PowerGridConsumers.host(blockEntity);
        if(consumer != null){ activate(consumer); baseInitialize(); return; }
        var storage = PowerGridDeviceConnectors.host(blockEntity);
        if(storage == null){ super.initialize(); return; }
        activate(storage);
        baseInitialize();
    }

    @Override public void tick(){
        var consumer = PowerGridConsumers.host(blockEntity);
        if(consumer != null){
            if(consumerCircuit == null) activate(consumer);
            PowerGridConsumers.synchronize(consumer);
            return;
        }
        var storage = PowerGridDeviceConnectors.host(blockEntity);
        if(storage != null){
            if(!shared || consumerCircuit != null) activate(storage);
            PowerGridDeviceConnectors.synchronize(storage);
            return;
        }
        if(shared){
            if(consumerCircuit != null) consumerCircuit.disable();
            if(circuit != null) circuit.disable();
            var pos = getPos().relative(blockEntity.getBlockState().getValue(DeviceConnectorBlock.FACING));
            if(!getWorld().isLoaded(pos)) return;
            shared = false;
            consumerCircuit = null;
            rebuildCircuit(false);
        }
        super.tick();
    }

    // These paths keep the native proxy from creating or serializing an additional FE store
    @Override protected boolean isProxy(){ return !shared && super.isProxy(); }
    @Override public Optional<ElectricBehaviour> getMainBehaviour(){ return shared ? Optional.empty() : super.getMainBehaviour(); }
    @Override public IFEBridgeHandler getBridgeBehaviour(){ return shared ? null : super.getBridgeBehaviour(); }
    @Override public boolean isFE(){ return !shared && super.isFE(); }
    @Override public long getBufferedAmount(){ return shared ? 0 : super.getBufferedAmount(); }

    @Override public void remove(){
        var storage = PowerGridDeviceConnectors.host(blockEntity);
        if(storage != null){
            PowerGridDeviceConnectors.synchronize(storage);
            PowerGridDeviceConnectors.invalidate(storage);
        }
        super.remove();
    }

    @Override public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket){
        super.read(tag, registries, clientPacket);
        legacyEnergy = Math.max(0, tag.getLong("GadgetsLegacyEnergy"));
    }

    @Override public void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket){
        super.write(tag, registries, clientPacket);
        if(legacyEnergy > 0) tag.putLong("GadgetsLegacyEnergy", legacyEnergy);
        else tag.remove("GadgetsLegacyEnergy");
    }

    void settle(ElectricalStorage storage, long tick){
        if(!shared || circuit == null || getWorld().isClientSide) return;
        if(legacyEnergy > 0) legacyEnergy -= storage.electricalStorage().receiveEnergy(legacyEnergy, false);
        circuit.settle(storage, tick, !getConnections().isEmpty());
    }

    void configure(long stored, long capacity, int connectors, double watts, double volts){
        if(shared && circuit != null) circuit.configure(stored, capacity, connectors, watts, volts, PowerGridWireLimits.amps(this));
    }

    void settle(ElectricalConsumer consumer){
        if(consumerCircuit == null || client()) return;
        if(legacyEnergy > 0) legacyEnergy -= consumer.electricalInput().receiveEnergy((int)Math.min(Integer.MAX_VALUE, legacyEnergy), false);
        consumerCircuit.settle(consumer, getWorld().getGameTime(), !getConnections().isEmpty());
    }

    void configureConsumer(ElectricalConsumer consumer, double watts){
        if(consumerCircuit != null) consumerCircuit.configure(consumer, watts, PowerGridWireLimits.amps(this));
    }

    private boolean client(){ return getWorld() != null && getWorld().isClientSide; }

    private long storedEnergy(){
        var consumer = PowerGridConsumers.host(blockEntity);
        if(consumer != null) return consumer.electricalInput().getEnergyStored();
        var storage = PowerGridDeviceConnectors.host(blockEntity);
        return storage == null ? 0 : Math.max(0, storage.electricalStorage().getEnergyStored());
    }

    private void activate(ElectricalStorage storage){
        consumerCircuit = null;
        var prev = super.getBridgeBehaviour();
        if(prev != null){
            legacyEnergy += Math.max(0, prev.getAmount());
            prev.setAmount(0);
        }
        circuit = new PowerGridStorageCircuit();
        shared = true;
        rebuildCircuit(false);
        PowerGridDeviceConnectors.invalidate(storage);
        PowerGridDeviceConnectors.refresh(storage);
    }

    private void activate(ElectricalConsumer consumer){
        var prev = super.getBridgeBehaviour();
        if(prev != null){ legacyEnergy += Math.max(0, prev.getAmount()); prev.setAmount(0); }
        circuit = null;
        consumerCircuit = new PowerGridConsumerCircuit();
        shared = true;
        rebuildCircuit(false);
    }
}
