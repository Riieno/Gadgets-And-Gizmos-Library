package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.kinetics.BearingAttachments;
import com.rieno.gadgetsandgizmos.lib.physics.SableAttachmentPoseApi;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Quaternionf;
import org.joml.Vector3d;

// Render only the visual links at the owner's fixed attachment points
public final class BearingLinkRenderer{
    private BearingLinkRenderer(){}
    public static void render(BlockEntity owner, float partialTick, PoseStack poses, MultiBufferSource buffers, int light, int overlay){
        if(!BearingAttachments.maglev(owner) || owner.getLevel() == null) return;
        var container = SubLevelContainer.getContainer(owner.getLevel()); if(container == null) return;
        SubLevel parent = Sable.HELPER.getContaining(owner);
        for(var head : BearingAttachments.heads(owner)){
            var child = container.getSubLevel(head.childId());
            if(child == null || child.isRemoved() || head.linkPos() == null) continue;
            var state = owner.getLevel().getBlockState(head.linkPos());
            if(state.isAir() || !state.hasProperty(BlockStateProperties.FACING)) continue;
            var normal = head.facing(); var linkNormal = state.getValue(BlockStateProperties.FACING);
            var base = owner.getBlockPos(); var link = head.linkPos();
            var baseAnchor = new Vector3d(base.getX() + .5, base.getY() + .5, base.getZ() + .5)
                    .add(normal.getStepX() * head.anchorDistance(), normal.getStepY() * head.anchorDistance(), normal.getStepZ() * head.anchorDistance());
            var childAnchor = new Vector3d(link.getX() + .5, link.getY() + .5, link.getZ() + .5)
                    .add(linkNormal.getStepX() * head.anchorDistance(), linkNormal.getStepY() * head.anchorDistance(), linkNormal.getStepZ() * head.anchorDistance());
            var pose = SableAttachmentPoseApi.relativeAlignedPose(parent == null ? null : pose(parent, partialTick), pose(child, partialTick), baseAnchor, childAnchor);
            var origin = pose.transformPosition(new Vector3d(link.getX(), link.getY(), link.getZ()), new Vector3d());
            poses.pushPose();
            poses.translate(origin.x - base.getX(), origin.y - base.getY(), origin.z - base.getZ());
            poses.mulPose(new Quaternionf(pose.orientation()));
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, poses, buffers, light, overlay);
            poses.popPose();
        }
    }
    private static Pose3dc pose(SubLevel body, float partialTick){
        return body instanceof ClientSubLevel client ? client.renderPose(partialTick) : body.logicalPose();
    }
}
