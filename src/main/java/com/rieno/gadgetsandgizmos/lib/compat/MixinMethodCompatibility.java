package com.rieno.gadgetsandgizmos.lib.compat;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.Extensions;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

import java.lang.reflect.Field;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Repair the visibility of a named static injector without changing its instructions
public final class MixinMethodCompatibility{

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        CONSTANTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static final Set<String> REGISTERED = ConcurrentHashMap.newKeySet();

    private MixinMethodCompatibility(){}


/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    public static void registerPrivateStaticHandler(String target, String mixin, String method){
        String key = target + ":" + mixin + ":" + method;
        if(!REGISTERED.add(key)) return;
        Object active = MixinEnvironment.getDefaultEnvironment().getActiveTransformer();
        if(!(active instanceof IMixinTransformer transformer)) throw new IllegalStateException("Mixin transformer is unavailable");
        ((Extensions)transformer.getExtensions()).add(new HandlerExtension(target.replace('.', '/'), mixin, method));
    }

    private record HandlerExtension(String target, String mixin, String method) implements IExtension{
        @Override public boolean checkActive(MixinEnvironment environment){ return true; }

        @Override public void preApply(ITargetClassContext ctx){
            if(!ctx.getClassNode().name.equals(target)) return;
            try{
                for(Object entry : (Iterable<?>)field(ctx.getClass(), "mixins").get(ctx)){
                    if(!(entry instanceof IMixinInfo info) || !info.getClassName().equals(mixin)) continue;
                    ClassNode node = info.getClassNode(0);
                    boolean changed = false;
                    for(var val : node.methods){
                        if(!val.name.equals(method) || (val.access & Opcodes.ACC_STATIC) == 0
                                || (val.access & Opcodes.ACC_PRIVATE) != 0) continue;
                        val.access = (val.access & ~(Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PRIVATE;
                        changed = true;
                    }
                    if(!changed) continue;
                    var getState = info.getClass().getDeclaredMethod("getState");
                    getState.setAccessible(true);
                    Object state = getState.invoke(info);
                    field(state.getClass(), "classNode").set(state, node);
                }
            }catch(ReflectiveOperationException err){
                throw new IllegalStateException("Cannot prepare static handler " + mixin + "." + method, err);
            }
        }

        @Override public void postApply(ITargetClassContext ctx){}
        @Override public void export(MixinEnvironment environment, String name, boolean force, ClassNode node){}
    }


/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        HELPERS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static Field field(Class<?> type, String name) throws NoSuchFieldException{
        for(Class<?> val = type; val != null; val = val.getSuperclass()){
            try{
                Field field = val.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            }catch(NoSuchFieldException ignored){}
        }
        throw new NoSuchFieldException(name);
    }
}
