package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialData;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntimeBridge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Collection;
import java.util.Map;
import java.util.function.Consumer;

// Older SDK copies keep their wire aliases but do not register competing loaders or synchronizers.
@Pseudo
@Mixin(targets = "com.rieno.guidedtutorials.tutorial.TutorialData", remap = false)
public abstract class LegacyTutorialDataMixin{
    @Shadow private static Map<ResourceLocation, ?> client;
    @Shadow private static Consumer<ResourceLocation> clientReset;
    @Redirect(method = "/^lambda\\$register\\$.*/", at = @At(value = "FIELD", target = "Lcom/rieno/guidedtutorials/tutorial/TutorialData;clientHistoryScope:Lcom/rieno/guidedtutorials/tutorial/TutorialHistoryStore$Scope;", opcode = 179), require = 0)
    private static void scope(@org.spongepowered.asm.mixin.injection.Coerce Object scope){
        TutorialRuntimeBridge.callOptional("tutorial.TutorialData", "receiveHistoryScope", scope);
    }

    @Shadow private static Map<ResourceLocation, ?> parseSchematics(Map<ResourceLocation, byte[]> raw){ throw new AssertionError(); }

    @Redirect(method = "/^lambda\\$register\\$.*/", at = @At(value = "INVOKE", target = "Lcom/rieno/guidedtutorials/tutorial/TutorialData;parseSchematics(Ljava/util/Map;)Ljava/util/Map;"), require = 0)
    private static Map<ResourceLocation, ?> schematics(Map<ResourceLocation, byte[]> raw){
        if(TutorialRuntime.active(TutorialRuntime.STANDALONE)) return parseSchematics(raw);
        TutorialData.receiveSchematicBytes(raw);
        return Map.of();
    }
    @Inject(method = "clientSchematics", at = @At("HEAD"), cancellable = true)
    private static void schematics(CallbackInfoReturnable<Map<?, ?>> ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue((Map<?, ?>)TutorialRuntimeBridge.convert(TutorialData.clientSchematics(), TutorialRuntime.STANDALONE));
    }
    @Inject(method = "localSchematics", at = @At("HEAD"), cancellable = true, require = 0)
    private static void locals(CallbackInfoReturnable<Map<?, ?>> ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue((Map<?, ?>)TutorialRuntimeBridge.convert(TutorialData.localSchematics(), TutorialRuntime.STANDALONE));
    }
    @Inject(method = "clientSchematic", at = @At("HEAD"), cancellable = true, require = 0)
    private static void schematic(ResourceLocation id, CallbackInfoReturnable<Object> ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(TutorialRuntimeBridge.convert(TutorialData.clientSchematic(id), TutorialRuntime.STANDALONE));
    }
    @Inject(method = "setLocalSchematics", at = @At("HEAD"), cancellable = true, require = 0)
    @SuppressWarnings("unchecked")
    private static void locals(Map<ResourceLocation, ?> schematics, CallbackInfo ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)){
            TutorialData.setLocalSchematics((Map<ResourceLocation, com.rieno.gadgetsandgizmos.lib.tutorial.TutorialSchematic>)TutorialRuntimeBridge.local(schematics));
            ci.cancel();
        }
    }


    @SuppressWarnings({"rawtypes", "unchecked"})
    @Redirect(method = "register", at = @At(value = "INVOKE", target = "Lnet/neoforged/bus/api/IEventBus;addListener(Ljava/util/function/Consumer;)V"))
    private static void ownerListeners(IEventBus bus, Consumer listener){
        if(TutorialRuntime.active(TutorialRuntime.STANDALONE) || bus != NeoForge.EVENT_BUS) bus.addListener(listener);
    }
    @Redirect(method = "/^lambda\\$register\\$.*/", at = @At(value = "FIELD", target = "Lcom/rieno/guidedtutorials/tutorial/TutorialData;client:Ljava/util/Map;", opcode = 179), require = 0)
    private static void catalog(Map<ResourceLocation, ?> tutorials){
        if(TutorialRuntime.active(TutorialRuntime.STANDALONE)) client = tutorials;
        else TutorialData.receiveJsonCatalog(TutorialData.jsonCatalog(tutorials));
    }
    @Redirect(method = "/^lambda\\$register\\$.*/", at = @At(value = "FIELD", target = "Lcom/rieno/guidedtutorials/tutorial/TutorialData;clientReset:Ljava/util/function/Consumer;", opcode = 178), require = 0)
    private static Consumer<ResourceLocation> resetHandler(){ return TutorialRuntime.active(TutorialRuntime.STANDALONE) ? clientReset : TutorialData::receiveReset; }

    @Inject(method = "clientTutorials", at = @At("HEAD"), cancellable = true)
    private static void tutorials(CallbackInfoReturnable<Map<?, ?>> ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue((Map<?, ?>)TutorialRuntimeBridge.convert(TutorialData.clientTutorials(), TutorialRuntime.STANDALONE));
    }
    @Inject(method = "serverTutorialIds", at = @At("HEAD"), cancellable = true)
    private static void ids(CallbackInfoReturnable<Collection<ResourceLocation>> ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(TutorialData.serverTutorialIds());
    }
    @Inject(method = "resetHistory", at = @At("HEAD"), cancellable = true)
    private static void reset(ServerPlayer player, ResourceLocation tutorial, CallbackInfo ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)){ TutorialData.resetHistory(player, tutorial); ci.cancel(); }
    }
}
