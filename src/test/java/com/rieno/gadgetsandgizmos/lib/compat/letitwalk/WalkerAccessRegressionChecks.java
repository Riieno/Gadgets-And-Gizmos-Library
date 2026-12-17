package com.rieno.gadgetsandgizmos.lib.compat.letitwalk;

import com.mojang.blaze3d.vertex.PoseStack;

import java.io.IOException;

public final class WalkerAccessRegressionChecks{
    public interface Host{
        Object walker();
    }

    public static class UnrelatedBlock{
        public void render(PoseStack stack){}
        public Object walker(){ throw new AssertionError("Unrelated walker method was invoked"); }
    }

    public static class CarriedCore implements Host{
        public void render(PoseStack stack){}
        @Override public Object walker(){ return this; }
    }

    private static final class ServerLoader extends ClassLoader{
        private int clientLoads;

        ServerLoader(){ super(WalkerAccessRegressionChecks.class.getClassLoader()); }

        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException{
            if(name.equals("com.mojang.blaze3d.vertex.PoseStack")){
                clientLoads++;
                throw new IllegalStateException("PoseStack unavailable on a dedicated server");
            }
            return super.loadClass(name, resolve);
        }

        Object create(Class<?> fixture) throws ReflectiveOperationException, IOException{
            String path = fixture.getName().replace('.', '/') + ".class";
            try(var input = getResourceAsStream(path)){
                if(input == null) throw new IOException(path);
                byte[] bytes = input.readAllBytes();
                return defineClass(fixture.getName(), bytes, 0, bytes.length).getConstructor().newInstance();
            }
        }
    }

    public static void main(String[] args) throws Exception{
        var server = new ServerLoader();
        Object other = server.create(UnrelatedBlock.class);
        Object host = server.create(CarriedCore.class);
        if(WalkerAccess.callOn(null, host, "walker") != null) throw new AssertionError("Missing host interface");
        if(WalkerAccess.callOn(Host.class, other, "walker") != null) throw new AssertionError("Foreign block accepted");
        if(WalkerAccess.callOn(Host.class, host, "walker") != host) throw new AssertionError("Carried core not resolved");
        if(server.clientLoads != 0) throw new AssertionError("Discovery requested client classes");
        try{
            other.getClass().getMethods();
            throw new AssertionError("The fixture failed to reproduce the original lookup failure");
        }catch(IllegalStateException expected){
            if(server.clientLoads != 1) throw expected;
        }
        System.out.println("PASS: Walker discovery skips unrelated blocks and resolves carried cores without client classes.");
    }
}
