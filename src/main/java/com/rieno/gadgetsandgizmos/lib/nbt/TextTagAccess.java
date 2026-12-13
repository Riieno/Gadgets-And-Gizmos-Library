package com.rieno.gadgetsandgizmos.lib.nbt;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

// Preserve long typed text without NBT's unsigned-short modified-UTF string limit
public final class TextTagAccess{
    private TextTagAccess(){}

    public static void put(CompoundTag tag, String key, String text){
        String value = text == null ? "" : text;
        int bytes = 0;
        for(int idx = 0; idx < value.length() && bytes <= 65535; idx++){
            char ch = value.charAt(idx);
            bytes += ch >= 1 && ch <= 127 ? 1 : ch <= 2047 ? 2 : 3;
        }
        if(bytes <= 65535){ tag.putString(key, value); return; }
        ListTag chunks = new ListTag();
        for(int idx = 0; idx < value.length(); idx += 16384)
            chunks.add(StringTag.valueOf(value.substring(idx, Math.min(value.length(), idx + 16384))));
        tag.put(key, chunks);
    }

    public static String get(CompoundTag tag, String key){
        if(tag.contains(key, Tag.TAG_LIST)){
            var chunks = tag.getList(key, Tag.TAG_STRING);
            StringBuilder text = new StringBuilder();
            for(int idx = 0; idx < chunks.size(); idx++) text.append(chunks.getString(idx));
            return text.toString();
        }
        if(!tag.contains(key, Tag.TAG_BYTE_ARRAY)) return tag.getString(key);
        byte[] data = tag.getByteArray(key);
        if((data.length & 1) != 0) throw new IllegalArgumentException("Invalid encoded text length");
        char[] chars = new char[data.length / 2];
        for(int idx = 0; idx < chars.length; idx++) chars[idx] = (char)((data[idx * 2] & 255) << 8 | data[idx * 2 + 1] & 255);
        return new String(chars);
    }

    public static boolean contains(CompoundTag tag, String key){
        return tag.contains(key, Tag.TAG_STRING) || tag.contains(key, Tag.TAG_BYTE_ARRAY) || tag.contains(key, Tag.TAG_LIST);
    }
}
