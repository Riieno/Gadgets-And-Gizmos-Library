package com.rieno.gadgetsandgizmos.lib.database;

import com.rieno.gadgetsandgizmos.lib.nbt.CompressedTagCodec;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HexFormat;

// Keep independently checked last-good documents in the same transaction as their primary records.
public final class SqliteDocumentSnapshots{
    private final String table;
    public SqliteDocumentSnapshots(String table){
        if(table == null || !table.matches("[a-zA-Z_][a-zA-Z0-9_]*")) throw new IllegalArgumentException("Invalid snapshot table name");
        this.table = table;
    }

    public void install(Connection connection) throws SQLException{
        try(var statement = connection.createStatement()){
            statement.execute("CREATE TABLE IF NOT EXISTS " + table + " (sequence INTEGER PRIMARY KEY AUTOINCREMENT, document_id TEXT NOT NULL, content_hash TEXT NOT NULL, document BLOB NOT NULL)");
            statement.execute("CREATE INDEX IF NOT EXISTS " + table + "_document ON " + table + " (document_id, sequence DESC)");
        }
    }

    public boolean contains(Connection connection, String id) throws SQLException{
        try(var statement = connection.prepareStatement("SELECT 1 FROM " + table + " WHERE document_id=? LIMIT 1")){
            statement.setString(1, id); try(var result = statement.executeQuery()){ return result.next(); }
        }
    }

    // The caller owns commit/rollback; a failed checkpoint must abort the primary write too.
    public void save(Connection connection, String id, CompoundTag document) throws SQLException{
        if(connection.getAutoCommit()) throw new SQLException("Document snapshots require an owning transaction");
        byte[] bytes;
        try{ bytes = CompressedTagCodec.encode(document); }
        catch(IOException | RuntimeException ex){ throw new SQLException("Cannot encode document checkpoint", ex); }
        String hash = hash(bytes);
        try(var statement = connection.prepareStatement("SELECT content_hash, document FROM " + table + " WHERE document_id=? ORDER BY sequence DESC LIMIT 1")){
            statement.setString(1, id);
            try(var result = statement.executeQuery()){
                if(result.next() && hash.equals(result.getString(1)) && hash.equals(hash(result.getBytes(2)))) return;
            }
        }
        try(var statement = connection.prepareStatement("INSERT INTO " + table + " (document_id, content_hash, document) VALUES (?, ?, ?)")){
            statement.setString(1, id); statement.setString(2, hash); statement.setBytes(3, bytes); statement.executeUpdate();
        }
        try(var statement = connection.prepareStatement("DELETE FROM " + table + " WHERE document_id=? AND sequence NOT IN (SELECT sequence FROM " + table + " WHERE document_id=? ORDER BY sequence DESC LIMIT 2)")){
            statement.setString(1, id); statement.setString(2, id); statement.executeUpdate();
        }
    }

    public @Nullable CompoundTag load(Connection connection, String id) throws SQLException{
        SQLException failure = null;
        try(var statement = connection.prepareStatement("SELECT content_hash, document FROM " + table + " WHERE document_id=? ORDER BY sequence DESC")){
            statement.setString(1, id);
            try(var result = statement.executeQuery()){
                while(result.next()){
                    try{
                        byte[] bytes = result.getBytes(2);
                        if(!result.getString(1).equals(hash(bytes))) throw new IOException("Document checkpoint checksum mismatch");
                        return CompressedTagCodec.decode(bytes);
                    }catch(IOException | RuntimeException ex){ failure = new SQLException("Cannot read document checkpoint", ex); }
                }
            }
        }
        if(failure != null) throw failure;
        return null;
    }

    private static String hash(byte[] bytes) throws SQLException{
        if(bytes == null) return "";
        try{ return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch(NoSuchAlgorithmException ex){ throw new SQLException("SHA-256 is unavailable", ex); }
    }
}
