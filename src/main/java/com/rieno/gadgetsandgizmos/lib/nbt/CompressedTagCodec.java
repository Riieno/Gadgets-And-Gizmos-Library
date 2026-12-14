package com.rieno.gadgetsandgizmos.lib.nbt;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

// Keep legacy compressed NBT readable while preserving strings beyond modified UTF's 65,535-byte limit.
public final class CompressedTagCodec{
    private static final byte[] HEADER = {'G', 'G', 'N', 'B', 'T', 1, 0, 0};
    private CompressedTagCodec(){}

    public static byte[] encode(CompoundTag value) throws IOException{
        ListTag paths = new ListTag();
        CompoundTag data = (CompoundTag)prepare(value, new ListTag(), paths, 0);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if(!paths.isEmpty()){
            output.write(HEADER);
            CompoundTag envelope = new CompoundTag();
            envelope.put("Data", data); envelope.put("TextPaths", paths);
            data = envelope;
        }
        try{ NbtIo.writeCompressed(data, output); }
        catch(RuntimeException ex){ throw new IOException("Cannot encode compressed document", ex); }
        return output.toByteArray();
    }

    public static CompoundTag decode(byte[] bytes) throws IOException{
        if(bytes == null || bytes.length == 0) throw new IOException("Missing compressed document");
        boolean extended = bytes.length >= HEADER.length && Arrays.equals(HEADER, Arrays.copyOf(bytes, HEADER.length));
        int offset = extended ? HEADER.length : 0;
        try{
            CompoundTag data = NbtIo.readCompressed(new ByteArrayInputStream(bytes, offset, bytes.length - offset), NbtAccounter.unlimitedHeap());
            if(!extended) return data;
            if(!data.contains("Data", Tag.TAG_COMPOUND) || !data.contains("TextPaths", Tag.TAG_LIST)) throw new IOException("Invalid compressed document envelope");
            CompoundTag root = data.getCompound("Data");
            for(Tag entry : data.getList("TextPaths", Tag.TAG_COMPOUND)) restore(root, (CompoundTag)entry);
            return root;
        }catch(RuntimeException ex){ throw new IOException("Cannot decode compressed document", ex); }
    }

    private static Tag prepare(Tag value, ListTag path, ListTag paths, int depth) throws IOException{
        if(depth > 500) throw new IOException("Document nesting exceeds the supported NBT depth");
        if(value instanceof StringTag text && longText(text.getAsString())){
            remember(paths, path, false);
            return encodedText(text.getAsString());
        }
        if(value instanceof CompoundTag compound){
            CompoundTag result = new CompoundTag();
            for(String key : compound.getAllKeys()){
                if(longText(key)) throw new IOException("NBT key exceeds the modified UTF limit");
                CompoundTag segment = new CompoundTag(); segment.putString("Key", key); path.add(segment);
                result.put(key, prepare(compound.get(key), path, paths, depth + 1)); path.removeLast();
            }
            return result;
        }
        if(value instanceof ListTag list){
            ListTag result = new ListTag();
            if(list.getElementType() == Tag.TAG_STRING && list.stream().anyMatch(tag -> longText(tag.getAsString()))){
                remember(paths, path, true);
                for(Tag text : list) result.add(encodedText(text.getAsString()));
            }else for(int idx = 0; idx < list.size(); idx++){
                CompoundTag segment = new CompoundTag(); segment.putInt("Index", idx); path.add(segment);
                result.add(prepare(list.get(idx), path, paths, depth + 1)); path.removeLast();
            }
            return result;
        }
        return value.copy();
    }

    private static boolean longText(String text){
        if(text.length() <= 21_845) return false;
        int bytes = 0;
        for(int idx = 0; idx < text.length(); idx++){
            char ch = text.charAt(idx);
            bytes += ch >= 1 && ch <= 127 ? 1 : ch <= 2047 ? 2 : 3;
            if(bytes > 65_535) return true;
        }
        return false;
    }

    private static ByteArrayTag encodedText(String text){
        byte[] bytes = new byte[Math.multiplyExact(text.length(), 2)];
        for(int idx = 0; idx < text.length(); idx++){
            bytes[idx * 2] = (byte)(text.charAt(idx) >>> 8); bytes[idx * 2 + 1] = (byte)text.charAt(idx);
        }
        return new ByteArrayTag(bytes);
    }

    private static StringTag decodedText(Tag value) throws IOException{
        if(!(value instanceof ByteArrayTag array)) throw new IOException("Missing encoded document text");
        byte[] bytes = array.getAsByteArray();
        if((bytes.length & 1) != 0) throw new IOException("Invalid encoded document text length");
        char[] chars = new char[bytes.length / 2];
        for(int idx = 0; idx < chars.length; idx++) chars[idx] = (char)((bytes[idx * 2] & 255) << 8 | bytes[idx * 2 + 1] & 255);
        return StringTag.valueOf(new String(chars));
    }

    private static void remember(ListTag paths, ListTag path, boolean list){
        CompoundTag entry = new CompoundTag(); entry.put("Path", path.copy()); entry.putBoolean("List", list); paths.add(entry);
    }

    private static void restore(CompoundTag root, CompoundTag entry) throws IOException{
        ListTag path = entry.getList("Path", Tag.TAG_COMPOUND);
        if(path.isEmpty()) throw new IOException("Missing encoded text path");
        Tag parent = root;
        for(int idx = 0; idx < path.size(); idx++){
            CompoundTag segment = path.getCompound(idx);
            Tag child;
            boolean key = segment.contains("Key", Tag.TAG_STRING);
            if(key && parent instanceof CompoundTag compound) child = compound.get(segment.getString("Key"));
            else if(!key && parent instanceof ListTag list && segment.contains("Index", Tag.TAG_INT)
                    && segment.getInt("Index") >= 0 && segment.getInt("Index") < list.size()) child = list.get(segment.getInt("Index"));
            else throw new IOException("Invalid encoded text path");
            if(idx < path.size() - 1){ parent = child; continue; }
            Tag restored;
            if(entry.getBoolean("List")){
                if(!(child instanceof ListTag list) || list.getElementType() != Tag.TAG_BYTE_ARRAY) throw new IOException("Invalid encoded text list");
                ListTag texts = new ListTag(); for(Tag text : list) texts.add(decodedText(text)); restored = texts;
            }else restored = decodedText(child);
            if(key) ((CompoundTag)parent).put(segment.getString("Key"), restored);
            else ((ListTag)parent).set(segment.getInt("Index"), restored);
        }
    }
}
