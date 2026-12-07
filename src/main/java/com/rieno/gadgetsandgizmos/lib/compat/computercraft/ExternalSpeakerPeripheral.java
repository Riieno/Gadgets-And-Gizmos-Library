package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.peripheral.speaker.SpeakerPeripheral;
import dan200.computercraft.shared.peripheral.speaker.SpeakerPosition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

// Reuse CC's native audio buffering, DFPWM stream and speaker events for an external block.
public final class ExternalSpeakerPeripheral extends SpeakerPeripheral{
    private final BlockEntity block;
    public ExternalSpeakerPeripheral(BlockEntity block){ this.block = block; }
    @Override protected ServerLevel getLevel(){ return com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi.serverLevel(block.getLevel()); }
    @Override protected SpeakerPosition getPosition(){ return SpeakerPosition.of(getLevel(), WorldSpaces.toWorldPosition(block, block.getBlockPos().getCenter())); }
    @Override public boolean equals(IPeripheral other){ return other instanceof ExternalSpeakerPeripheral speaker && speaker.block == block; }
}
