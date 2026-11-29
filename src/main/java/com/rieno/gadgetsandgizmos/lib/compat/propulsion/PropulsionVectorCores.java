package com.rieno.gadgetsandgizmos.lib.compat.propulsion;

import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;

// Let other thrusters host Propulsion's Vector Core, which moves their thrust onto the centre of mass
public final class PropulsionVectorCores{
    private static final ResourceLocation ITEM = ResourceLocation.fromNamespaceAndPath("createpropulsion", "vector_core");
    private static final String STATE = "dev.propulsionteam.propulsionsimulated.content.propulsion_core.VectorCoreState";
    private static final String CONFIG = "dev.propulsionteam.propulsionsimulated.PropulsionConfig";
    private static final double DEFAULT_OUTPUT_PN = 1000.0D;
    private static volatile Methods methods;

    private record Methods(@Nullable Method working, @Nullable Method syncDepleted){}

    private PropulsionVectorCores(){}

    public static boolean isVectorCore(@Nullable ItemStack stack){
        return stack != null && !stack.isEmpty() && ITEM.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    // Enabled and not worn out, falling back to its durability when the nightly API is unavailable
    public static boolean isWorking(ItemStack stack){
        if(!isVectorCore(stack)) return false;
        Method method = methods().working();
        if(method != null){
            try{ return Boolean.TRUE.equals(method.invoke(null, stack)); }
            catch(ReflectiveOperationException | IllegalArgumentException ignored){}
        }
        return !stack.isDamageableItem() || stack.getDamageValue() < stack.getMaxDamage() - 1;
    }

    // Keep the core's depleted flag in step with its durability; true when the shown state changed
    public static boolean syncDepleted(ItemStack stack, long gameTime){
        Method method = isVectorCore(stack) ? methods().syncDepleted() : null;
        if(method == null) return false;
        try{ return Boolean.TRUE.equals(method.invoke(null, stack, gameTime)); }
        catch(ReflectiveOperationException | IllegalArgumentException ignored){ return false; }
    }

    // Durability wear for one tick at a thrust, matching Propulsion's (thrust / output)^0.7 / 20 drain
    public static double wearPerTick(double thrust){
        if(!(thrust > 0.0D) || !Double.isFinite(thrust)) return 0.0D;
        return Math.pow(thrust / outputPn(), 0.7D) / 20.0D;
    }

    // Wear a core for one tick of thrust and return the fractional wear carried into the next tick
    public static double wear(ItemStack stack, ServerLevel level, double carried, double thrust){
        double wear = Math.max(0.0D, carried) + wearPerTick(thrust);
        int damage = (int)wear;
        if(damage > 0 && isVectorCore(stack)){
            // The core's own damage hook stops it one point short of breaking, leaving it depleted
            stack.hurtAndBreak(damage, level, (ServerPlayer)null, item -> {});
            wear -= damage;
        }
        return wear;
    }

    // Centre of mass of the sublevel carrying a block entity, in that sublevel's local coordinates
    public static @Nullable Vec3 centerOfMass(BlockEntity host){
        if(!(SableLevelApi.containing(host) instanceof ServerSubLevel server)) return null;
        var center = server.getMassTracker().getCenterOfMass();
        return center == null ? null : new Vec3(center.x(), center.y(), center.z());
    }

    private static double outputPn(){
        try{
            Class<?> config = Class.forName(CONFIG, false, PropulsionVectorCores.class.getClassLoader());
            Object value = config.getField("VECTOR_CORE_OUTPUT_PN").get(null);
            Object resolved = value.getClass().getMethod("get").invoke(value);
            if(resolved instanceof Number number && number.doubleValue() > 0.0D) return number.doubleValue();
        }catch(ReflectiveOperationException | LinkageError | RuntimeException ignored){}
        return DEFAULT_OUTPUT_PN;
    }

    private static Methods methods(){
        Methods res = methods;
        if(res != null) return res;
        Method working = null, sync = null;
        try{
            Class<?> state = Class.forName(STATE, false, PropulsionVectorCores.class.getClassLoader());
            working = state.getMethod("isWorking", ItemStack.class);
            sync = state.getMethod("syncDepleted", ItemStack.class, long.class);
        }catch(ReflectiveOperationException | LinkageError ignored){}
        res = new Methods(working, sync);
        methods = res;
        return res;
    }
}
