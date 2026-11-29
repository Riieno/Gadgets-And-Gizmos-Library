package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

// Bind filesystem operations and bounded file handles to game-thread ScriptCallable requests
public final class ScriptStorageApi{
    private ScriptStorageApi(){}
    public static ScriptCallable bind(Supplier<ScriptFileStorage> source){
        return args -> {
            try{ return CompletableFuture.completedFuture(call(source.get(), args)); }
            catch(Exception ex){ return CompletableFuture.failedFuture(ex); }
        };
    }
    private static Object[] call(ScriptFileStorage storage, List<Object> args) throws IOException{
        String method = text(args, 0);
        if(method.equals("available")) return new Object[]{storage != null};
        if(storage == null) throw new IOException("No storage media is connected");
        String path = ScriptFiles.path(text(args, 1));
        return switch(method){
            case "exists" -> new Object[]{storage.exists(path)};
            case "isDir" -> new Object[]{storage.directory(path)};
            case "isReadOnly" -> new Object[]{storage.readOnly(path)};
            case "list" -> new Object[]{storage.list(path).stream().map(ScriptFileStorage.Entry::name).toList()};
            case "getSize" -> new Object[]{storage.directory(path) ? 0 : storage.read(path).length};
            case "getCapacity" -> new Object[]{directory(storage, path).capacity()};
            case "getFreeSpace" -> new Object[]{directory(storage, path).freeSpace()};
            case "getDrive" -> new Object[]{path.startsWith("disk") ? path.split("/")[0] : "acc"};
            case "makeDir" -> { storage.mkdir(path); yield new Object[0]; }
            case "delete" -> { storage.delete(path); yield new Object[0]; }
            case "move" -> { storage.move(path, ScriptFiles.path(text(args, 2))); yield new Object[0]; }
            case "copy" -> { ScriptFiles.copy(storage, path, storage, ScriptFiles.path(text(args, 2)), false); yield new Object[0]; }
            case "open" -> {
                String mode = args.size() > 2 ? text(args, 2) : "r";
                try{ yield new Object[]{new Handle(storage, path, mode).methods()}; }
                catch(IOException ex){ yield new Object[]{null, ex.getMessage()}; }
            }
            default -> throw new IOException("Unknown filesystem operation");
        };
    }
    private static ScriptStorageCapacity directory(ScriptFileStorage storage, String path) throws IOException{
        return ScriptStorageCapacity.of(storage, path);
    }
    private static String text(List<Object> args, int idx){
        if(idx >= args.size() || !(args.get(idx) instanceof String text)) throw new IllegalArgumentException("Expected a string");
        return text;
    }
    private static final class Handle{
        private final ScriptFileStorage storage;
        private final String path;
        private final boolean reading, binary;
        private byte[] data;
        private int offset;
        private boolean closed;
        private Handle(ScriptFileStorage storage, String path, String mode) throws IOException{
            if(!List.of("r", "rb", "w", "wb", "a", "ab").contains(mode)) throw new IOException("Unsupported file mode");
            this.storage = storage; this.path = path; reading = mode.startsWith("r"); binary = mode.endsWith("b");
            if(storage.directory(path)) throw new IOException("Cannot open a directory");
            if(reading) data = storage.read(path);
            else{
                ScriptFiles.writable(storage, path);
                if(!storage.directory(ScriptFiles.parent(path))) throw new IOException("The parent directory is unavailable");
                data = mode.startsWith("a") && storage.exists(path) ? storage.read(path) : new byte[0];
                if(!mode.startsWith("a") || !storage.exists(path)) storage.write(path, data);
            }
        }
        private Map<String, Object> methods(){
            Map<String, Object> methods = new LinkedHashMap<>();
            for(String name : List.of("readAll", "readLine", "read", "write", "writeLine", "flush", "close")){
                methods.put(name, (ScriptCallable)args -> {
                    try{ return CompletableFuture.completedFuture(invoke(name, args)); }
                    catch(Exception ex){ return CompletableFuture.failedFuture(ex); }
                });
            }
            return methods;
        }
        private Object[] invoke(String name, List<Object> args) throws IOException{
            if(closed) throw new IOException("File is closed");
            storage.exists(path);
            switch(name){
                case "close", "flush" -> {
                    if(!reading) storage.write(path, data);
                    if(name.equals("close")) closed = true;
                    return new Object[0];
                }
                case "write", "writeLine" -> {
                    if(reading) throw new IOException("File is read only");
                    Object value = args.isEmpty() ? "" : args.getFirst();
                    byte[] next = binary && value instanceof Number number ? new byte[]{(byte)number.intValue()}
                            : String.valueOf(value).getBytes(binary ? StandardCharsets.ISO_8859_1 : StandardCharsets.UTF_8);
                    int length = next.length + (name.equals("writeLine") ? 1 : 0);
                    if(data.length + length > ScriptFiles.MAX_FILE_BYTES) throw new IOException("The file exceeds 1 MiB");
                    int previous = data.length; data = Arrays.copyOf(data, previous + length);
                    System.arraycopy(next, 0, data, previous, next.length);
                    if(name.equals("writeLine")) data[data.length - 1] = '\n';
                    return new Object[0];
                }
                default -> {
                    if(!reading) throw new IOException("File is write only");
                    if(offset >= data.length) return new Object[]{name.equals("readAll") ? "" : null};
                    int end = data.length;
                    if(name.equals("readLine")){
                        end = offset; while(end < data.length && data[end] != '\n') end++;
                    }else if(name.equals("read")){
                        int count = args.isEmpty() ? 1 : ((Number)args.getFirst()).intValue();
                        if(count < 0 || count > 32768) throw new IOException("Invalid read length");
                        end = Math.min(end, offset + count);
                    }
                    if(end - offset > 32768) throw new IOException("The read exceeds the script text limit");
                    byte[] result = Arrays.copyOfRange(data, offset, end);
                    offset = name.equals("readLine") && end < data.length ? end + 1 : end;
                    if(binary && name.equals("read") && args.isEmpty()) return new Object[]{result[0] & 255};
                    return new Object[]{binary ? result : new String(result, StandardCharsets.UTF_8)};
                }
            }
        }
    }
}
