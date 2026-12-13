package com.rieno.gadgetsandgizmos.lib.mixin;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

// Load optional library mixins only when their target mods and classes are available
public final class GadgetsNGizmosLibraryMixinConfigPlugin implements IMixinConfigPlugin {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Constants
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicBoolean LOGGED_HELD_DISABLE = new AtomicBoolean(false);
    private static final AtomicBoolean LOGGED_PRECISE_DISABLE = new AtomicBoolean(false);
    private static final AtomicBoolean LOGGED_VIRTUAL_DISABLE = new AtomicBoolean(false);
    private static final AtomicBoolean LOGGED_AEROWORKS_COMPAT = new AtomicBoolean(false);

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                              MAIN
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Handle the load event
    @Override
    public void onLoad(String mixinPackage) {
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Get the ref mapper config
    @Override
    public String getRefMapperConfig() {
        return null;
    }

    // Check if this should apply mixin
    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if(mixinClassName.endsWith(".SwivelBearingOffsetMixin")) return MixinCompatibility.canApply(targetClassName, "simulated", "sable", "create");
        if(mixinClassName.endsWith(".NumismaticsServerTooltipMixin"))
            return net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.DEDICATED_SERVER
                    && MixinCompatibility.isModLoaded("numismatics") && MixinCompatibility.canApply(targetClassName, "create");
        if(mixinClassName.endsWith(".ViewScenePostEffectsMixin")) return MixinCompatibility.canApply(targetClassName, "sta");
        if(mixinClassName.endsWith(".ViewSceneEmbersDepthMixin")) return MixinCompatibility.canApply(targetClassName, "embers");
        if(mixinClassName.endsWith(".IrisBatchMetadataAccess")) return MixinCompatibility.isModLoaded("iris")
                && MixinCompatibility.isModLoaded("sodium")
                && MixinCompatibility.hasField("net.irisshaders.iris.mixin.vertices.MixinBufferBuilder", "currentBlock", "I")
                && MixinCompatibility.hasField("net.irisshaders.iris.mixin.vertices.MixinBufferBuilder", "currentLocalPosX", "I")
                && MixinCompatibility.hasField("net.irisshaders.iris.mixin.vertices.MixinBufferBuilder", "currentLocalPosY", "I")
                && MixinCompatibility.hasField("net.irisshaders.iris.mixin.vertices.MixinBufferBuilder", "currentLocalPosZ", "I")
                && MixinCompatibility.hasField("net.irisshaders.iris.mixin.vertices.MixinBufferBuilder", "currentRenderType", "B");
        if(mixinClassName.endsWith(".LegacyTutorialIsolationMixin")) return com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime.legacyStandalone()
                && MixinCompatibility.canApply(targetClassName, "guidedtutorials");
        if(mixinClassName.contains(".LegacyTutorial")) return com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime.legacyStandalone()
                && com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime.active("gadgetsngizmos") && MixinCompatibility.canApply(targetClassName, "guidedtutorials");
        if(mixinClassName.endsWith(".AeroCameraSyncGravityMixin"))
            return MixinCompatibility.canApply(targetClassName, "sable", "aero_cam_sync");
        if(mixinClassName.contains(".SubLevelGravity")) return MixinCompatibility.isModLoaded("sable");
        if(mixinClassName.endsWith("WriterMixin") && mixinClassName.contains(".Sodium")) return MixinCompatibility.isModLoaded("sodium");
        // Ponder supplies Catnip itself, so this hook does not require Create.
        if(targetClassName.startsWith("net.createmod.ponder.")) return MixinCompatibility.canApply(targetClassName, "ponder");
        if(!com.rieno.gadgetsandgizmos.lib.compat.OptionalModules.isAvailable(mixinClassName)) return false;
        if(mixinClassName.endsWith(".WheelMountControlMixin") || mixinClassName.endsWith(".WheelMountControlDbwMixin")){
            if(!MixinCompatibility.canApply(targetClassName, "offroad", "create", "sable")) return false;
            return mixinClassName.endsWith(".WheelMountControlDbwMixin") == MixinCompatibility.isModLoaded("drivebywire");
        }
        if(targetClassName.startsWith("dan200.computercraft.")) return MixinCompatibility.canApply(targetClassName, "computercraft");
        if(mixinClassName.endsWith(".CreateScheduleEntryScopeMixin")) return scheduleScopesCovered(targetClassName);
        if(mixinClassName.endsWith(".CreateScheduleDestinationsMixin") || mixinClassName.endsWith(".CreateDestinationSuggestionsAccess"))
            return MixinCompatibility.canApply(targetClassName, "create");
        if(targetClassName.startsWith("dev.emi.emi.")) return MixinCompatibility.canApply(targetClassName, "emi");
        if(targetClassName.startsWith("dev.propulsionteam.propulsionsimulated.")) return MixinCompatibility.canApply(targetClassName, "createpropulsion");
        if(targetClassName.startsWith("mezz.jei.")) return MixinCompatibility.canApply(targetClassName, "jei");
        if(mixinClassName.endsWith(".ContraptionLightsBeaconDiscoveryMixin"))
            return MixinCompatibility.canApply(targetClassName, "contraptionlights", "sable");
        if(mixinClassName.endsWith(".SubLevelShaderBlockMetadataMixin"))
            return MixinCompatibility.isModLoaded("sable") && MixinCompatibility.isModLoaded("iris");
        if(targetClassName.startsWith("org.patryk3211.powergrid.")) return MixinCompatibility.canApply(targetClassName, "powergrid");
        if(mixinClassName.endsWith(".SableClientPoseContextMixin")) return MixinCompatibility.isModLoaded("sable");
        if(mixinClassName.endsWith(".SubLevelBlockEntityFrustumMixin")) return MixinCompatibility.canApply(targetClassName, "sable");
        if(mixinClassName.endsWith(".SablePhysicalConnectionMixin") || mixinClassName.endsWith(".SableConstraintRemovalMixin")
                || mixinClassName.endsWith(".SablePhysicsBodyMixin"))
            return MixinCompatibility.canApply(targetClassName, "sable");
        if("com.rieno.gadgetsandgizmos.lib.mixin.ViewSceneEntityCullingMixin".equals(mixinClassName)){
            return MixinCompatibility.isModLoaded("entityculling");
        }
        if(targetClassName.startsWith("com.verr1.synaxis.")) return MixinCompatibility.canApply(targetClassName, "synaxis");
        if(targetClassName.startsWith("ace.flight.")) return MixinCompatibility.canApply(targetClassName, "create_flight_control");
        if(targetClassName.startsWith("dev.eriksonn.aeronautics.")) return MixinCompatibility.canApply(targetClassName, "aeronautics");
        if(targetClassName.startsWith("dev.simulated_team.simulated.")) return MixinCompatibility.canApply(targetClassName, "simulated");
        if(targetClassName.startsWith("foundry.veil.")) return MixinCompatibility.canApply(targetClassName, "veil");
        if(targetClassName.startsWith("net.caffeinemc.mods.sodium.")) return MixinCompatibility.canApply(targetClassName, "sodium");
        if(targetClassName.startsWith("net.irisshaders.iris.")) return MixinCompatibility.canApply(targetClassName, "iris");
        if(targetClassName.startsWith("me.cortex.voxy.")) return MixinCompatibility.canApply(targetClassName, "voxy");
        if(targetClassName.startsWith("com.seibel.distanthorizons.")) return MixinCompatibility.canApply(targetClassName, "distanthorizons");
        // -----------------------------------------------------OPTIONAL COMPAT---------------------------------------------------
        if ("com.rieno.gadgetsandgizmos.lib.mixin.AeroworksServoPreciseAngleOutputMixin".equals(mixinClassName)) {
            boolean loaded = MixinCompatibility.canApply(targetClassName, "aeroworks");
            if (loaded && LOGGED_AEROWORKS_COMPAT.compareAndSet(false, true)) {
                LOGGER.info("[GadgetsNGizmos][Compat] Enabled Aeroworks precise-angle compatibility");
            }
            return loaded;
        }

        // -----------------------------------------------------HELD ANGLE OPT OUT------------------------------------------------
        if (isDisabled("disableHeldAngleMixins")
                && "com.rieno.gadgetsandgizmos.lib.mixin.KineticBlockEntityHeldAngleMixin".equals(mixinClassName)) {
            if (LOGGED_HELD_DISABLE.compareAndSet(false, true)) {
                LOGGER.warn("[GadgetsNGizmos][Mixin] Disabled KineticBlockEntityHeldAngleMixin");
            }
            return false;
        }

        // -----------------------------------------------------PRECISE ANGLE OPT OUT---------------------------------------------
        if (isDisabled("disablePreciseAngleMixins")
                && ("com.rieno.gadgetsandgizmos.lib.mixin.KineticBlockEntityPreciseAngleOutputMixin".equals(mixinClassName)
                || "com.rieno.gadgetsandgizmos.lib.mixin.HandCrankPreciseAngleOutputMixin".equals(mixinClassName)
                || "com.rieno.gadgetsandgizmos.lib.mixin.ValveHandlePreciseAngleOutputMixin".equals(mixinClassName)
                || "com.rieno.gadgetsandgizmos.lib.mixin.SteeringWheelPreciseAngleOutputMixin".equals(mixinClassName)
                || "com.rieno.gadgetsandgizmos.lib.mixin.SequencedGearshiftPreciseAngleOutputMixin".equals(mixinClassName))) {
            if (LOGGED_PRECISE_DISABLE.compareAndSet(false, true)) {
                LOGGER.warn("[GadgetsNGizmos][Mixin] Disabled precise-angle mixins");
            }
            return false;
        }

        // -----------------------------------------------------VIRTUAL KINETIC OPT OUT-------------------------------------------
        if (isDisabled("disableVirtualKineticMixins")
                && ("com.rieno.gadgetsandgizmos.lib.mixin.VirtualKineticBlockEntityMixin".equals(mixinClassName)
                || "com.rieno.gadgetsandgizmos.lib.mixin.VirtualKineticBlockEntityStateMixin".equals(mixinClassName)
                || "com.rieno.gadgetsandgizmos.lib.mixin.VirtualKineticSmartBlockEntityMixin".equals(mixinClassName)
                || "com.rieno.gadgetsandgizmos.lib.mixin.VirtualKineticNetworkMixin".equals(mixinClassName)
                || "com.rieno.gadgetsandgizmos.lib.mixin.VirtualKineticRotationPropagatorMixin".equals(mixinClassName))) {
            if (LOGGED_VIRTUAL_DISABLE.compareAndSet(false, true)) {
                LOGGER.warn("[GadgetsNGizmos][Mixin] Disabled virtual-kinetic mixins");
            }
            return false;
        }

        return true;
    }

    // Check the current and legacy system property names
    private static boolean isDisabled(String option) {
        return Boolean.getBoolean("gadgetsngizmos." + option)
                || Boolean.getBoolean("ct." + option);
    }

    // Apply schedule scopes only while the injected methods are every reader of Create's type lists
    private static boolean scheduleScopesCovered(String targetClassName) {
        if (!MixinCompatibility.canApply(targetClassName, "create")) return false;
        String owner = "com/simibubi/create/content/trains/schedule/Schedule";
        Set<String> readers = new java.util.HashSet<>(MixinCompatibility.fieldReaders(targetClassName, owner, "INSTRUCTION_TYPES"));
        readers.addAll(MixinCompatibility.fieldReaders(targetClassName, owner, "CONDITION_TYPES"));
        boolean covered = !readers.isEmpty()
                && Set.of("startEditing", "lambda$startEditing$4", "lambda$startEditing$5").containsAll(readers);
        if (!covered) LOGGER.warn("[GadgetsNGizmos][Compat] Create schedule editor changed; schedule entry scopes are disabled");
        return covered;
    }

    // Accept the targets
    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    // Get the mixins
    @Override
    public List<String> getMixins() {
        return null;
    }

    // Prepare a library mixin application
    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    // Post the apply
    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
