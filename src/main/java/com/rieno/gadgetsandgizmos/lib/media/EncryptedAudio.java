package com.rieno.gadgetsandgizmos.lib.media;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.SecretKey;
import javax.crypto.spec.IvParameterSpec;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.security.GeneralSecurityException;
import java.util.Arrays;

// Decode an owning mod's AES audio envelope while accepting ordinary resource-pack audio
public final class EncryptedAudio{
    private static final int IV_LENGTH = 16;

    private EncryptedAudio(){}

    // The envelope contains the supplied magic, a 16-byte IV and AES/CBC/PKCS5Padding ciphertext
    public static InputStream open(InputStream input, byte[] magic, SecretKey key) throws IOException{
        try{
            byte[] header = input.readNBytes(magic.length + IV_LENGTH);
            if(header.length < magic.length + IV_LENGTH || !Arrays.equals(magic, Arrays.copyOf(header, magic.length))){
                return new SequenceInputStream(new ByteArrayInputStream(header), input);
            }
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, key, new IvParameterSpec(Arrays.copyOfRange(header, magic.length, header.length)));
            return new CipherInputStream(input, cipher);
        }catch(GeneralSecurityException err){
            IOException failure = new IOException("Could not decrypt audio resource", err);
            close(input, failure);
            throw failure;
        }catch(IOException err){
            close(input, err);
            throw err;
        }
    }

    private static void close(InputStream input, IOException failure){
        try{ input.close(); }
        catch(IOException err){ failure.addSuppressed(err); }
    }
}
