package com.rieno.gadgetsandgizmos.lib.sound.stream;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

// Keep decoder dependencies private, including versions already supplied by Minecraft or another mod.
final class AudioDecoderRuntime{
    private static final String BACKEND = "com.rieno.gadgetsandgizmos.lib.sound.stream.LavaAudioDecoder";
    private AudioDecoderRuntime(){}
    static AudioDecoder create(AudioStreamPolicy policy){
        try{ return (AudioDecoder)RuntimeHolder.TYPE.getConstructor(AudioStreamPolicy.class).newInstance(policy); }
        catch(ReflectiveOperationException | LinkageError error){ throw new IllegalStateException("Cannot load the bundled audio decoder", error); }
    }
    private static final class RuntimeHolder{
        static final Class<?> TYPE = load();
        private static Class<?> load(){
            try{
                String root = "/META-INF/libraries/audio/";
                String index;
                try(var input = AudioDecoderRuntime.class.getResourceAsStream(root + "audio-libraries.list")){
                    if(input == null) throw new IOException("Missing bundled audio library index");
                    index = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                }
                var directory = Files.createTempDirectory("gadgetsngizmos-audio-"); directory.toFile().deleteOnExit();
                var urls = new java.util.ArrayList<URL>();
                for(String name : index.lines().toList()){
                    if(!name.matches("[a-zA-Z0-9._-]+\\.jar")) throw new IOException("Invalid bundled audio library name");
                    var file = directory.resolve(name);
                    try(var input = AudioDecoderRuntime.class.getResourceAsStream(root + name)){
                        if(input == null) throw new IOException("Missing bundled audio library " + name);
                        Files.copy(input, file);
                    }
                    file.toFile().deleteOnExit(); urls.add(file.toUri().toURL());
                }
                return Class.forName(BACKEND, true, new Loader(urls.toArray(URL[]::new)));
            }catch(IOException | ClassNotFoundException error){ throw new IllegalStateException("Cannot load private audio libraries", error); }
        }
    }
    private static final class Loader extends URLClassLoader{
        Loader(URL[] urls){ super(urls, AudioDecoderRuntime.class.getClassLoader()); }
        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException{
            boolean backend = name.equals(BACKEND) || name.startsWith(BACKEND + "$");
            boolean dependency = name.startsWith("com.sedmelluq.") || name.startsWith("dev.arbjerg.")
                    || name.startsWith("org.apache.") || name.startsWith("com.fasterxml.") || name.startsWith("org.mozilla.")
                    || name.startsWith("org.jsoup.") || name.startsWith("net.iharder.") || name.startsWith("org.json.");
            if(!backend && !dependency) return super.loadClass(name, resolve);
            synchronized(getClassLoadingLock(name)){
                Class<?> type = findLoadedClass(name);
                if(type == null){
                    if(backend){
                        try(var input = getParent().getResourceAsStream(name.replace('.', '/') + ".class")){
                            if(input == null) throw new IOException("Missing audio backend");
                            byte[] bytes = input.readAllBytes(); type = defineClass(name, bytes, 0, bytes.length);
                        }catch(IOException error){ throw new ClassNotFoundException(name, error); }
                    }else type = findClass(name);
                }
                if(resolve) resolveClass(type); return type;
            }
        }
        @Override public URL getResource(String name){ URL url = findResource(name); return url == null ? super.getResource(name) : url; }
    }
}
