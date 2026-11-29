package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.core.terminal.Terminal;

import java.lang.reflect.InvocationTargetException;
import java.nio.ByteBuffer;

// Delegate cell conversion to the installed Unicode provider instead of assuming bytes are cells
public final class ComputerCraftUnicodeText{
    private ComputerCraftUnicodeText(){}
    public static boolean available(){ return MixinCompatibility.isModLoaded("cc_tweaked_unicode_support"); }
    public static String decode(ByteBuffer text) throws LuaException{
        try{
            var type = Class.forName("ru.sanseddy.cctweakedunicodesupport.text.Utf8");
            String bytes = (String)type.getMethod("asByteString", ByteBuffer.class).invoke(null, text.duplicate());
            return (String)type.getMethod("decode", String.class).invoke(null, bytes);
        }catch(ReflectiveOperationException ex){ throw error(ex); }
    }
    public static void blit(Terminal terminal, ByteBuffer text, ByteBuffer front, ByteBuffer back) throws LuaException{
        try{
            Class.forName("ru.sanseddy.cctweakedunicodesupport.text.TermBlitHelper")
                    .getMethod("blit", Terminal.class, ByteBuffer.class, ByteBuffer.class, ByteBuffer.class)
                    .invoke(null, terminal, text, front, back);
        }catch(ReflectiveOperationException ex){ throw error(ex); }
    }
    private static LuaException error(ReflectiveOperationException ex){
        Throwable cause = ex instanceof InvocationTargetException invocation ? invocation.getCause() : ex;
        return cause instanceof LuaException lua ? lua : new LuaException("Unicode terminal conversion failed: " + cause.getMessage());
    }
}
