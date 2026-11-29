package com.rieno.gadgetsandgizmos.lib.client.model;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

// Map connected textures using the quad's actual UV axes without an optional mod backend
public final class ConnectedSurfaceAtlas{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public enum Pattern{ OMNIDIRECTIONAL, HORIZONTAL, PERIMETER }
    private final ResourceLocation source, target;
    private final Pattern pattern;
    private final PatchProvider patches;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public ConnectedSurfaceAtlas(ResourceLocation source, ResourceLocation target, Pattern pattern){
        this(source, target, pattern, null);
    }
    public ConnectedSurfaceAtlas(ResourceLocation source, ResourceLocation target, Pattern pattern, @Nullable PatchProvider patches){
        this.source = Objects.requireNonNull(source); this.target = Objects.requireNonNull(target);
        this.pattern = Objects.requireNonNull(pattern);
        this.patches = patches == null ? (state, face, tile) -> {
            int sheet = pattern == Pattern.OMNIDIRECTIONAL ? 8 : 2;
            return List.of(new Patch(Region.FULL, Region.pixels(tile % sheet, tile / sheet, 1, 1, sheet, sheet)));
        } : patches;
    }

    public boolean matches(BakedQuad quad){ return source.equals(quad.getSprite().contents().name()); }
    private static TextureAtlasSprite sprite(ResourceLocation id){ return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(id); }
    private static Vec3 position(int[] vertices, int idx){
        return new Vec3(Float.intBitsToFloat(vertices[idx * 8]), Float.intBitsToFloat(vertices[idx * 8 + 1]), Float.intBitsToFloat(vertices[idx * 8 + 2]));
    }
    private static boolean connected(int mask, Direction first, Direction second){
        var offset = first.getNormal();
        int x = offset.getX(), y = offset.getY(), z = offset.getZ();
        if(second != null){ x += second.getStepX(); y += second.getStepY(); z += second.getStepZ(); }
        return (mask & 1 << (x + 1 + 3 * (y + 1) + 9 * (z + 1))) != 0;
    }

    // Infer texture directions from baked geometry so block rotations and UV locks stay aligned
    private static Direction axis(BakedQuad quad, boolean vertical){
        int[] vertices = quad.getVertices(); int uv = vertical ? 5 : 4;
        float low = Float.POSITIVE_INFINITY, high = Float.NEGATIVE_INFINITY;
        for(int idx = 0; idx < 4; idx++){
            float val = Float.intBitsToFloat(vertices[idx * 8 + uv]); low = Math.min(low, val); high = Math.max(high, val);
        }
        Vec3 delta = Vec3.ZERO;
        for(int idx = 0; idx < 4; idx++) delta = delta.add(position(vertices, idx).scale(Float.intBitsToFloat(vertices[idx * 8 + uv]) > (low + high) / 2 ? 1 : -1));
        return Direction.getNearest(delta.x, delta.y, delta.z);
    }
    public List<BakedQuad> map(BlockState state, BakedQuad quad, int mask, int touching){
        int tile;
        if(pattern == Pattern.PERIMETER){
            Direction up = quad.getDirection().getAxis().isVertical() && state.hasProperty(HorizontalDirectionalBlock.FACING)
                    ? state.getValue(HorizontalDirectionalBlock.FACING).getClockWise() : Direction.UP;
            tile = (connected(touching, up, null) ? 1 : 0) | (connected(touching, up.getOpposite(), null) ? 2 : 0);
        }else{
            Direction right = axis(quad, false), up = axis(quad, true).getOpposite();
            boolean l = connected(mask, right.getOpposite(), null), r = connected(mask, right, null);
            if(pattern == Pattern.HORIZONTAL) tile = !l && !r ? 0 : !r ? 3 : !l ? 2 : 1;
            else{
                boolean u = connected(mask, up, null), d = connected(mask, up.getOpposite(), null);
                tile = omni(u, d, l, r, u && l && connected(mask, up, right.getOpposite()), u && r && connected(mask, up, right),
                        d && l && connected(mask, up.getOpposite(), right.getOpposite()), d && r && connected(mask, up.getOpposite(), right));
            }
        }
        return mapQuad(state, quad, tile);
    }

    // Select the existing eight-by-eight atlas including exposed inner corners
    public static int omni(boolean u, boolean d, boolean l, boolean r, boolean tl, boolean tr, boolean bl, boolean br){
        int x = (u ? 1 : 0) + (d ? 2 : 0), y = (l ? 1 : 0) + (r ? 2 : 0);
        int missing = (u ? 0 : 1) + (d ? 0 : 1) + (l ? 0 : 1) + (r ? 0 : 1);
        if(missing == 0){ x += (tr ? 1 : 0) + (tl ? 2 : 0); y += (br ? 2 : 0) + (bl ? 1 : 0); }
        if(missing == 1){
            if(!r && (tl || bl)){ y = 4; x = -1 + (bl ? 1 : 0) + (tl ? 2 : 0); }
            if(!l && (tr || br)){ y = 5; x = -1 + (br ? 1 : 0) + (tr ? 2 : 0); }
            if(!d && (tl || tr)){ y = 6; x = -1 + (tl ? 1 : 0) + (tr ? 2 : 0); }
            if(!u && (bl || br)){ y = 7; x = -1 + (bl ? 1 : 0) + (br ? 2 : 0); }
        }
        if(missing == 2 && (u && l && tl || d && l && bl || u && r && tr || d && r && br)) x += 3;
        return x + 8 * y;
    }

    // Subdivide the original rectangular face without moving its surface or changing its winding
    private List<BakedQuad> mapQuad(BlockState state, BakedQuad quad, int connections){
        List<Patch> layout = Objects.requireNonNull(patches.patches(state, quad.getDirection(), connections), "layout");
        List<BakedQuad> res = new ArrayList<>(layout.size());
        float[] u = new float[4], v = new float[4];
        float minU = Float.POSITIVE_INFINITY, minV = Float.POSITIVE_INFINITY;
        float maxU = Float.NEGATIVE_INFINITY, maxV = Float.NEGATIVE_INFINITY;
        int[] source = quad.getVertices();
        Vec3[] positions = new Vec3[4];
        for(int idx = 0; idx < 4; idx++){
            positions[idx] = position(source, idx);
            u[idx] = (Float.intBitsToFloat(source[idx * 8 + 4]) - quad.getSprite().getU0()) / (quad.getSprite().getU1() - quad.getSprite().getU0());
            v[idx] = (Float.intBitsToFloat(source[idx * 8 + 5]) - quad.getSprite().getV0()) / (quad.getSprite().getV1() - quad.getSprite().getV0());
            minU = Math.min(minU, u[idx]); maxU = Math.max(maxU, u[idx]);
            minV = Math.min(minV, v[idx]); maxV = Math.max(maxV, v[idx]);
        }
        if(maxU <= minU || maxV <= minV) return List.of(quad);
        for(Patch patch : layout){
            var target = patch.sprite == null ? sprite(this.target)
                    : Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(patch.sprite);
            int[] vertices = source.clone();
            for(int idx = 0; idx < 4; idx++){
                boolean right = u[idx] > (minU + maxU) / 2, bottom = v[idx] > (minV + maxV) / 2;
                float pu = (right ? patch.face.maxU : patch.face.minU) / 16;
                float pv = (bottom ? patch.face.maxV : patch.face.minV) / 16;
                double x = 0, y = 0, z = 0;
                for(int corner = 0; corner < 4; corner++){
                    boolean cornerRight = u[corner] > (minU + maxU) / 2;
                    boolean cornerBottom = v[corner] > (minV + maxV) / 2;
                    float weight = (cornerRight ? pu : 1 - pu) * (cornerBottom ? pv : 1 - pv);
                    x += positions[corner].x * weight;
                    y += positions[corner].y * weight;
                    z += positions[corner].z * weight;
                }
                vertices[idx * 8] = Float.floatToRawIntBits((float)x);
                vertices[idx * 8 + 1] = Float.floatToRawIntBits((float)y);
                vertices[idx * 8 + 2] = Float.floatToRawIntBits((float)z);
                vertices[idx * 8 + 4] = Float.floatToRawIntBits(target.getU(
                        (patch.atlas.minU + (patch.atlas.maxU - patch.atlas.minU) * u[idx]) / 16));
                vertices[idx * 8 + 5] = Float.floatToRawIntBits(target.getV(
                        (patch.atlas.minV + (patch.atlas.maxV - patch.atlas.minV) * v[idx]) / 16));
            }
            res.add(new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), target,
                    quad.isShade(), quad.hasAmbientOcclusion()));
        }
        return res;
    }

    // Supply immutable patch layouts for one state, face and connected texture index
    @FunctionalInterface
    public interface PatchProvider{
        // Resolve atlas regions without accessing mutable world or renderer state
        List<Patch> patches(BlockState state, Direction face, int connections);
    }

    // Pair a destination face rectangle with its source atlas rectangle
    public record Patch(Region face, Region atlas, @Nullable ResourceLocation sprite){
        // Reject incomplete patches before a chunk starts baking
        public Patch{
            Objects.requireNonNull(face, "face");
            Objects.requireNonNull(atlas, "atlas");
        }

        // Use the behaviour's target atlas when no separate patch sprite is needed
        public Patch(Region face, Region atlas){
            this(face, atlas, null);
        }
    }

    // Express face and atlas bounds in the same zero-to-sixteen UV units as block models
    public record Region(float minU, float minV, float maxU, float maxV){
        public static final Region FULL = new Region(0, 0, 16, 16);

        // Require a nonempty rectangle inside its face or atlas
        public Region{
            if(!(minU >= 0 && minV >= 0 && maxU <= 16 && maxV <= 16 && maxU > minU && maxV > minV)){
                throw new IllegalArgumentException("Texture regions must fit within zero-to-sixteen UV bounds");
            }
        }

        // Convert a pixel rectangle without assuming a square atlas or uniform cell layout
        public static Region pixels(int x, int y, int width, int height, int atlasWidth, int atlasHeight){
            if(atlasWidth <= 0 || atlasHeight <= 0) throw new IllegalArgumentException("Atlas dimensions must be positive");
            return new Region(x * 16F / atlasWidth, y * 16F / atlasHeight,
                    (x + width) * 16F / atlasWidth, (y + height) * 16F / atlasHeight);
        }
    }
}
